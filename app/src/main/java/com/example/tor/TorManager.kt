package com.example.tor

import IPtProxy.Controller
import IPtProxy.IPtProxy
import IPtProxy.OnTransportEvents
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.os.IBinder
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.prefs.BridgeType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.freehaven.tor.control.RawEventListener
import net.freehaven.tor.control.TorControlConnection
import org.torproject.jni.TorService
import java.io.File
import java.net.ServerSocket
import java.util.concurrent.ConcurrentHashMap

class TorManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _torState = MutableStateFlow(TorUiState())
    val torState: StateFlow<TorUiState> = _torState.asStateFlow()

    private var torService: TorService? = null
    private var controlConnection: TorControlConnection? = null
    private var isBound = false
    private var connectJob: Job? = null
    private var controlJob: Job? = null
    private var statusReceiverRegistered = false
    private var autoRetryUsed = false

    @Volatile
    private var isIntentionalStop = false

    @Volatile
    private var activeSessionToken: Long = 0L

    private var shutdownDeferred: CompletableDeferred<Unit>? = null

    private var ptController: Controller? = null
    private val activePtTransports = mutableSetOf<String>()

    private var activeBridgeType: BridgeType = BridgeType.NONE
    private var activeCustomBridges: String = ""

    private val circuitRefreshMutex = Mutex()
    private val relayAddressCache = ConcurrentHashMap<String, String>()

    @Volatile
    private var lastAutoCircuitRefreshAtMs: Long = 0L

    private val bootstrapProgressRegex = Regex("""PROGRESS=(\d+)""")
    private val bootstrapSummaryRegex = Regex("""SUMMARY="([^"]+)"""")

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                TorService.ACTION_STATUS -> handleStatusBroadcast(
                    intent.getStringExtra(TorService.EXTRA_STATUS) ?: return
                )
                TorService.ACTION_ERROR -> {
                    val err = intent.getStringExtra(Intent.EXTRA_TEXT)
                        ?.takeIf { it.isNotBlank() }
                        ?: "Tor daemon stopped unexpectedly"
                    // Ignore expected socket EOF errors emitted while intentionally shutting down an old instance
                    if (isIntentionalStop || _torState.value.status == TorConnectionStatus.DISCONNECTED) {
                        Log.d(TAG, "Ignoring expected shutdown TorService error: $err")
                        return
                    }
                    appendLog("[ERR] $err")
                    teardownServiceBindingOnly()
                    shutdownDeferred?.complete(Unit)
                    _torState.update {
                        it.copy(
                            status = TorConnectionStatus.ERROR,
                            bootstrapProgress = 0,
                            bootstrapSummary = "Tor connection failed",
                            errorMessage = err,
                            activeCircuits = emptyList(),
                            primaryCircuit = null
                        )
                    }
                }
            }
        }
    }

    private fun handleStatusBroadcast(statusStr: String) {
        when (statusStr) {
            TorService.STATUS_ON -> {
                if (isIntentionalStop) return
                autoRetryUsed = false
                val port = resolveSocksPort()
                _torState.update {
                    it.copy(
                        status = TorConnectionStatus.CONNECTED,
                        bootstrapProgress = 100,
                        bootstrapSummary = "Connected to Tor network",
                        socksPort = port,
                        errorMessage = null
                    )
                }
                scope.launch(Dispatchers.IO) { refreshCircuitsInternal(force = true) }
            }
            TorService.STATUS_STARTING -> {
                if (isIntentionalStop) return
                _torState.update {
                    if (it.status == TorConnectionStatus.CONNECTED) it
                    else it.copy(
                        status = TorConnectionStatus.BOOTSTRAPPING,
                        bootstrapSummary = "Starting Tor daemon...",
                        errorMessage = null
                    )
                }
            }
            TorService.STATUS_STOPPING -> {
                _torState.update {
                    if (isIntentionalStop || it.status == TorConnectionStatus.ERROR || it.status == TorConnectionStatus.DISCONNECTED) it
                    else it.copy(bootstrapSummary = "Stopping Tor daemon...")
                }
            }
            TorService.STATUS_OFF -> {
                teardownServiceBindingOnly()
                shutdownDeferred?.complete(Unit)
                if (isIntentionalStop) return
                _torState.update {
                    if (it.status == TorConnectionStatus.ERROR) {
                        it
                    } else {
                        it.copy(
                            status = TorConnectionStatus.DISCONNECTED,
                            bootstrapProgress = 0,
                            bootstrapSummary = "Disconnected from Tor",
                            activeCircuits = emptyList(),
                            primaryCircuit = null
                        )
                    }
                }
            }
        }
    }

    private val rawEventListener = RawEventListener { keyword, data ->
        if (data == null) return@RawEventListener
        when (keyword) {
            "STATUS_CLIENT" -> parseStatusClientEvent(data)
            "CIRC" -> {
                if (_torState.value.status == TorConnectionStatus.CONNECTED &&
                    (data.contains("BUILT") || data.contains("CLOSED") || data.contains("FAILED"))
                ) {
                    val now = System.currentTimeMillis()
                    if (now - lastAutoCircuitRefreshAtMs >= 1500L) {
                        lastAutoCircuitRefreshAtMs = now
                        scope.launch(Dispatchers.IO) { refreshCircuitsInternal(force = false) }
                    }
                }
            }
            "NOTICE", "WARN", "ERR" -> {
                appendLog("[$keyword] $data")
                if (keyword == "WARN" || keyword == "ERR") {
                    val lower = data.lowercase()
                    if (lower.contains("clock") || lower.contains("skew")) {
                        _torState.update {
                            if (it.status == TorConnectionStatus.BOOTSTRAPPING) {
                                it.copy(bootstrapSummary = "Device clock mismatch detected — check date & time")
                            } else it
                        }
                    } else if (lower.contains("no route") || lower.contains("network is unreachable")) {
                        _torState.update {
                            if (it.status == TorConnectionStatus.BOOTSTRAPPING) {
                                it.copy(bootstrapSummary = "Network unreachable — check Wi-Fi or mobile data")
                            } else it
                        }
                    }
                }
            }
        }
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as? TorService.LocalBinder ?: return
            torService = binder.service
            isBound = true
            startControlPortMonitor(activeSessionToken)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            torService = null
            controlConnection = null
            isBound = false
            shutdownDeferred?.complete(Unit)
        }
    }

    fun configureBridges(bridgeType: BridgeType, customLines: String) {
        activeBridgeType = bridgeType
        activeCustomBridges = customLines
    }

    fun connect(
        bridgeType: BridgeType = activeBridgeType,
        customLines: String = activeCustomBridges,
        forceResetCache: Boolean = false
    ) {
        activeBridgeType = bridgeType
        activeCustomBridges = customLines

        if (_torState.value.status == TorConnectionStatus.BOOTSTRAPPING ||
            _torState.value.status == TorConnectionStatus.CONNECTED
        ) {
            return
        }

        autoRetryUsed = forceResetCache
        launchTorInternal(
            bridgeType = bridgeType,
            customLines = customLines,
            clearConsensusCache = forceResetCache,
            mustWaitForStop = false
        )
    }

    /**
     * Atomically stops any running Tor instance, waits for native libtor & ControlSocket teardown,
     * starts requested Pluggable Transports (obfs4 / Snowflake / WebTunnel), and connects cleanly.
     */
    fun reconnectWithBridges(bridgeType: BridgeType, customLines: String) {
        activeBridgeType = bridgeType
        activeCustomBridges = customLines
        autoRetryUsed = false
        val wasRunningOrStarting = isBound ||
            torService != null ||
            _torState.value.status == TorConnectionStatus.CONNECTED ||
            _torState.value.status == TorConnectionStatus.BOOTSTRAPPING
        launchTorInternal(
            bridgeType = bridgeType,
            customLines = customLines,
            clearConsensusCache = false,
            mustWaitForStop = wasRunningOrStarting
        )
    }

    private fun launchTorInternal(
        bridgeType: BridgeType,
        customLines: String,
        clearConsensusCache: Boolean,
        mustWaitForStop: Boolean
    ) {
        connectJob?.cancel()
        val sessionToken = ++activeSessionToken

        connectJob = scope.launch {
            registerReceiverIfNeeded()

            val pendingShutdown = shutdownDeferred
            if (mustWaitForStop || isBound || torService != null || pendingShutdown != null) {
                isIntentionalStop = true
                val waiter = pendingShutdown ?: CompletableDeferred<Unit>().also { shutdownDeferred = it }
                _torState.update {
                    it.copy(
                        status = TorConnectionStatus.BOOTSTRAPPING,
                        bootstrapProgress = 2,
                        bootstrapSummary = "Restarting Tor with ${bridgeType.displayName}...",
                        errorMessage = null
                    )
                }
                teardownServiceBindingOnly()
                runCatching { context.stopService(Intent(context, TorService::class.java)) }
                withTimeoutOrNull(3000L) { waiter.await() }
                // Brief settle delay so native libtor runLock & ControlSocket finish releasing
                delay(350L)
                shutdownDeferred = null
            }

            if (sessionToken != activeSessionToken) return@launch
            isIntentionalStop = false

            _torState.update {
                it.copy(
                    status = TorConnectionStatus.BOOTSTRAPPING,
                    bootstrapProgress = 5,
                    bootstrapSummary = if (bridgeType == BridgeType.NONE) {
                        "Preparing Tor configuration..."
                    } else {
                        "Starting ${bridgeType.displayName} transport..."
                    },
                    errorMessage = null
                )
            }

            withContext(Dispatchers.IO) {
                stopAllPluggableTransports()
                cleanupStaleTorFiles(clearConsensusCache)
                val transportPorts = startNeededPluggableTransports(bridgeType, customLines)
                writeTorrcConfiguration(bridgeType, customLines, transportPorts)
            }

            if (sessionToken != activeSessionToken) return@launch

            _torState.update {
                it.copy(
                    status = TorConnectionStatus.BOOTSTRAPPING,
                    bootstrapProgress = 5,
                    bootstrapSummary = if (bridgeType == BridgeType.NONE) {
                        "Launching Tor Onion Routing..."
                    } else {
                        "Launching Tor with ${bridgeType.displayName}..."
                    },
                    errorMessage = null
                )
            }

            try {
                val monitorIntent = Intent(context, AnomahTorService::class.java)
                runCatching {
                    ContextCompat.startForegroundService(context, monitorIntent)
                }.onFailure { e ->
                    Log.w(TAG, "Monitor foreground service deferred: ${e.message}")
                }

                val intent = Intent(context, TorService::class.java).apply {
                    action = TorService.ACTION_START
                }
                context.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
                runCatching { context.startService(intent) }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start TorService", e)
                _torState.update {
                    it.copy(
                        status = TorConnectionStatus.ERROR,
                        bootstrapProgress = 0,
                        bootstrapSummary = "Failed to launch Tor daemon",
                        errorMessage = e.localizedMessage ?: "Unknown Tor startup error"
                    )
                }
            }
        }
    }

    fun disconnect() {
        connectJob?.cancel()
        connectJob = null
        activeSessionToken++
        autoRetryUsed = false
        isIntentionalStop = true
        val waiter = CompletableDeferred<Unit>()
        shutdownDeferred = waiter

        teardownServiceBindingOnly()
        runCatching { context.stopService(Intent(context, TorService::class.java)) }
        runCatching { context.stopService(Intent(context, AnomahTorService::class.java)) }

        scope.launch(Dispatchers.IO) {
            stopAllPluggableTransports()
            withTimeoutOrNull(2500L) { waiter.await() }
            if (shutdownDeferred === waiter) {
                shutdownDeferred = null
                isIntentionalStop = false
            }
        }

        _torState.update {
            TorUiState(
                status = TorConnectionStatus.DISCONNECTED,
                bootstrapProgress = 0,
                bootstrapSummary = "Disconnected from Tor network"
            )
        }
    }

    private fun teardownServiceBindingOnly() {
        controlJob?.cancel()
        controlJob = null
        try {
            controlConnection?.let {
                runCatching { it.removeRawEventListener(rawEventListener) }
            }
        } catch (_: Exception) {}
        controlConnection = null
        torService = null
        if (isBound) {
            runCatching { context.unbindService(serviceConnection) }
            isBound = false
        }
    }

    private fun getOrCreatePtController(): Controller? {
        ptController?.let { return it }
        return runCatching {
            runCatching { go.Seq.setContext(context.applicationContext) }
            val ptStateDir = File(context.cacheDir, "pt_state").apply { mkdirs() }.absolutePath
            val controller = Controller(
                ptStateDir,
                true,
                false,
                "INFO",
                object : OnTransportEvents {
                    override fun connected(name: String?) {
                        if (!name.isNullOrBlank()) {
                            appendLog("[PT] $name transport ready")
                        }
                    }

                    override fun error(name: String?, error: Exception?) {
                        val msg = error?.localizedMessage ?: "transport error"
                        appendLog("[WARN] PT $name: $msg")
                    }

                    override fun stopped(name: String?, error: Exception?) {
                        if (error != null && !isIntentionalStop) {
                            appendLog("[WARN] PT $name stopped: ${error.localizedMessage}")
                        }
                    }
                }
            )
            ptController = controller
            controller
        }.onFailure { err ->
            Log.w(TAG, "IPtProxy initialization unavailable: ${err.message}")
            appendLog("[WARN] Transport proxy unavailable: ${err.message}")
        }.getOrNull()
    }

    private fun startNeededPluggableTransports(
        bridgeType: BridgeType,
        customLines: String
    ): Map<String, Int> {
        val needed = mutableSetOf<String>()
        when (bridgeType) {
            BridgeType.NONE -> Unit
            BridgeType.OBFS4 -> needed += IPtProxy.Obfs4
            BridgeType.SNOWFLAKE -> needed += IPtProxy.Snowflake
            BridgeType.CUSTOM -> {
                customLines.lines().forEach { raw ->
                    val lower = raw.trim().lowercase()
                    when {
                        lower.contains("obfs4") -> needed += IPtProxy.Obfs4
                        lower.contains("snowflake") -> needed += IPtProxy.Snowflake
                        lower.contains("webtunnel") -> needed += IPtProxy.Webtunnel
                        lower.contains("meek_lite") -> needed += IPtProxy.MeekLite
                    }
                }
            }
        }
        if (needed.isEmpty()) return emptyMap()

        val controller = getOrCreatePtController() ?: return emptyMap()
        val ports = mutableMapOf<String, Int>()

        for (transport in needed) {
            runCatching {
                if (transport == IPtProxy.Snowflake) {
                    controller.snowflakeBrokerUrl = "https://snowflake-broker.torproject.net/"
                    controller.snowflakeFrontDomains = "www.cdn77.com,www.phpmyadmin.net"
                    controller.snowflakeIceServers =
                        "stun:stun.l.google.com:19302,stun:stun.antisip.com:3478,stun:stun.ekiga.net"
                    controller.snowflakeMaxPeers = 2L
                }
                controller.start(transport, "")
                val port = controller.port(transport).toInt()
                if (port > 0) {
                    activePtTransports += transport
                    ports[transport] = port
                    appendLog("[PT] Started $transport on 127.0.0.1:$port")
                }
            }.onFailure { err ->
                Log.w(TAG, "Failed to start transport $transport", err)
                appendLog("[WARN] Could not start $transport: ${err.localizedMessage}")
            }
        }
        return ports
    }

    private fun stopAllPluggableTransports() {
        val controller = ptController ?: return
        val toStop = activePtTransports.toList()
        activePtTransports.clear()
        for (transport in toStop) {
            runCatching { controller.stop(transport) }
        }
    }

    suspend fun requestNewIdentity(): Boolean = withContext(Dispatchers.IO) {
        val conn = controlConnection ?: return@withContext false
        return@withContext try {
            conn.signal("NEWNYM")
            appendLog("[CONTROL] SIGNAL NEWNYM issued — rotating circuits")
            delay(450)
            refreshCircuitsInternal(force = true)
            true
        } catch (e: Exception) {
            Log.e(TAG, "NEWNYM signal failed", e)
            false
        }
    }

    suspend fun refreshCircuits() = withContext(Dispatchers.IO) {
        refreshCircuitsInternal(force = true)
    }

    private fun startControlPortMonitor(sessionToken: Long) {
        controlJob?.cancel()
        controlJob = scope.launch(Dispatchers.IO) {
            var attempts = 0
            var conn: TorControlConnection? = null
            while (isActive && sessionToken == activeSessionToken && attempts < 80) {
                conn = runCatching { torService?.torControlConnection }.getOrNull()
                if (conn != null) break
                attempts++
                delay(300)
            }

            if (sessionToken != activeSessionToken || isIntentionalStop) return@launch

            if (conn == null) {
                teardownServiceBindingOnly()
                runCatching { context.stopService(Intent(context, TorService::class.java)) }
                _torState.update {
                    it.copy(
                        status = TorConnectionStatus.ERROR,
                        bootstrapProgress = 0,
                        bootstrapSummary = "Tor control socket timed out",
                        errorMessage = "Timed out connecting to Tor daemon — tap Retry"
                    )
                }
                return@launch
            }

            controlConnection = conn
            runCatching {
                conn.addRawEventListener(rawEventListener)
                conn.setEvents(listOf("STATUS_CLIENT", "CIRC", "NOTICE", "WARN", "ERR"))
            }

            val version = runCatching { conn.getInfo("version") }.getOrDefault("")
            val socksPort = resolveSocksPort()
            _torState.update {
                it.copy(torVersion = version, socksPort = socksPort)
            }

            var lastObservedProgress = _torState.value.bootstrapProgress
            var lastProgressChangedAt = System.currentTimeMillis()
            var warnedSlowHandshake = false

            // Poll bootstrap-phase and handle stall recovery until 100% connected
            while (isActive && sessionToken == activeSessionToken && !isIntentionalStop) {
                val bootstrapInfo = runCatching { conn.getInfo("status/bootstrap-phase") }.getOrNull()
                if (bootstrapInfo != null) {
                    parseStatusClientEvent(bootstrapInfo)
                }
                val portNow = resolveSocksPort()
                if (portNow > 0 && portNow != _torState.value.socksPort) {
                    _torState.update { it.copy(socksPort = portNow) }
                }

                val currentState = _torState.value
                if (currentState.status == TorConnectionStatus.CONNECTED) {
                    refreshCircuitsInternal(force = true)
                    break
                }

                val now = System.currentTimeMillis()
                if (currentState.bootstrapProgress != lastObservedProgress) {
                    lastObservedProgress = currentState.bootstrapProgress
                    lastProgressChangedAt = now
                    warnedSlowHandshake = false
                } else if (currentState.bootstrapProgress < 20) {
                    val stalledMs = now - lastProgressChangedAt
                    val stallHint = if (activeBridgeType == BridgeType.NONE) {
                        "Handshaking at ${currentState.bootstrapProgress}% — network may be slowing direct Tor (try Bridges)"
                    } else {
                        "Connecting via ${activeBridgeType.displayName} (${currentState.bootstrapProgress}%)..."
                    }
                    if (stalledMs > 25_000L && !warnedSlowHandshake) {
                        warnedSlowHandshake = true
                        _torState.update {
                            if (it.status == TorConnectionStatus.BOOTSTRAPPING) {
                                it.copy(bootstrapSummary = stallHint)
                            } else it
                        }
                    } else if (stalledMs > 55_000L) {
                        if (!autoRetryUsed) {
                            autoRetryUsed = true
                            appendLog("[WARN] Bootstrap stalled at ${currentState.bootstrapProgress}%, resetting Tor cache and retrying...")
                            withContext(Dispatchers.Main.immediate) {
                                launchTorInternal(
                                    bridgeType = activeBridgeType,
                                    customLines = activeCustomBridges,
                                    clearConsensusCache = true,
                                    mustWaitForStop = true
                                )
                            }
                            return@launch
                        } else {
                            teardownServiceBindingOnly()
                            runCatching { context.stopService(Intent(context, TorService::class.java)) }
                            stopAllPluggableTransports()
                            _torState.update {
                                it.copy(
                                    status = TorConnectionStatus.ERROR,
                                    bootstrapProgress = 0,
                                    bootstrapSummary = "Timed out at ${currentState.bootstrapProgress}%",
                                    errorMessage = if (activeBridgeType == BridgeType.NONE) {
                                        "Direct Tor handshake timed out. Try obfs4 or Snowflake in Bridge Settings."
                                    } else {
                                        "${activeBridgeType.displayName} bridge timed out — tap Retry or switch Bridge type."
                                    }
                                )
                            }
                            return@launch
                        }
                    }
                }

                delay(750)
            }
        }
    }

    private fun parseStatusClientEvent(data: String) {
        if (!data.contains("BOOTSTRAP") || isIntentionalStop) return
        val progress = bootstrapProgressRegex.find(data)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val summary = bootstrapSummaryRegex.find(data)?.groupValues?.getOrNull(1)
        val port = resolveSocksPort()
        _torState.update { current ->
            val nextProgress = progress ?: current.bootstrapProgress
            val isReady = nextProgress >= 100
            current.copy(
                status = if (isReady) TorConnectionStatus.CONNECTED else TorConnectionStatus.BOOTSTRAPPING,
                bootstrapProgress = nextProgress.coerceIn(0, 100),
                bootstrapSummary = summary ?: current.bootstrapSummary,
                socksPort = if (port > 0) port else current.socksPort,
                errorMessage = null
            )
        }
    }

    private suspend fun refreshCircuitsInternal(force: Boolean = false) {
        if (!force && circuitRefreshMutex.isLocked) return
        circuitRefreshMutex.withLock {
            val conn = controlConnection ?: return
            val rawCircuits = runCatching { conn.getInfo("circuit-status") }.getOrNull() ?: return
            val parsed = rawCircuits.lines()
                .filter { it.isNotBlank() }
                .mapNotNull { line -> parseCircuitLine(conn, line) }
                .filter { it.status == "BUILT" && it.nodes.isNotEmpty() }

            _torState.update { state ->
                val preferred = parsed.firstOrNull { it.nodes.size >= 3 } ?: parsed.firstOrNull()
                state.copy(
                    activeCircuits = parsed,
                    primaryCircuit = preferred
                )
            }
        }
    }

    private fun parseCircuitLine(conn: TorControlConnection, line: String): TorCircuitInfo? {
        val parts = line.trim().split(" ")
        if (parts.size < 3) return null
        val circId = parts[0]
        val status = parts[1]
        val pathToken = parts.getOrNull(2) ?: return null
        if (pathToken.startsWith("BUILD_FLAGS=") || pathToken.startsWith("PURPOSE=")) {
            return null
        }

        val hopTokens = pathToken.split(",").filter { it.isNotBlank() }
        val nodes = hopTokens.mapIndexed { index, hop ->
            val fpAndNick = hop.split("~", "=")
            val fingerprint = fpAndNick.getOrNull(0)?.removePrefix("$") ?: hop
            val nickname = fpAndNick.getOrNull(1)?.takeIf { it.isNotBlank() }
                ?: "Relay-${fingerprint.take(6)}"
            val role = when {
                index == 0 -> "Guard"
                index == hopTokens.lastIndex && hopTokens.size >= 2 -> "Exit"
                else -> "Middle"
            }
            val addressInfo = lookupRelayAddress(conn, fingerprint)
            TorCircuitNode(
                fingerprint = fingerprint.take(12),
                nickname = nickname,
                role = role,
                addressInfo = addressInfo
            )
        }
        return TorCircuitInfo(circuitId = circId, status = status, nodes = nodes)
    }

    private fun lookupRelayAddress(conn: TorControlConnection, fingerprint: String): String {
        val cleanFp = fingerprint.removePrefix("$")
        relayAddressCache[cleanFp]?.let { return it }
        val ns = runCatching { conn.getInfo("ns/id/$cleanFp") }.getOrNull() ?: return "Tor Relay"
        val rLine = ns.lines().firstOrNull { it.startsWith("r ") } ?: return "Tor Relay"
        val tokens = rLine.split(" ")
        val ip = tokens.getOrNull(6)
        if (!ip.isNullOrBlank()) {
            if (relayAddressCache.size > 300) {
                relayAddressCache.clear()
            }
            relayAddressCache[cleanFp] = ip
            return ip
        }
        return "Tor Relay"
    }

    private fun resolveSocksPort(): Int {
        val servicePort = runCatching { torService?.socksPort ?: -1 }.getOrDefault(-1)
        if (servicePort > 0) return servicePort
        val connPort = runCatching {
            val listeners = controlConnection?.getInfo("net/listeners/socks") ?: ""
            listeners.substringAfterLast(":").trim().removeSuffix("\"").toIntOrNull() ?: -1
        }.getOrDefault(-1)
        return if (connPort > 0) connPort else 9050
    }

    private fun cleanupStaleTorFiles(clearConsensusCache: Boolean) {
        runCatching {
            val serviceDir = context.getDir("TorService", Context.MODE_PRIVATE)
            val dataDir = File(serviceDir, "data")
            if (dataDir.exists()) {
                File(dataDir, "lock").delete()
                File(dataDir, "ControlSocket").delete()
                if (clearConsensusCache) {
                    dataDir.listFiles()?.forEach { f ->
                        if (f.name.startsWith("cached-") || f.name == "state") {
                            f.delete()
                        }
                    }
                }
            }
            if (clearConsensusCache) {
                val cacheDir = File(context.cacheDir, "TorService")
                if (cacheDir.exists()) {
                    cacheDir.deleteRecursively()
                }
            }
        }
    }

    private fun isLocalPortAvailable(port: Int): Boolean {
        return runCatching {
            ServerSocket(port).use { true }
        }.getOrDefault(false)
    }

    private fun writeTorrcConfiguration(
        bridgeType: BridgeType,
        customLines: String,
        transportPorts: Map<String, Int>
    ) {
        try {
            val torrcFile = runCatching { TorService.getTorrc(context) }.getOrNull()
                ?: File(context.filesDir, "torrc")
            torrcFile.parentFile?.mkdirs()

            val socksPortConfig = if (isLocalPortAvailable(9050)) "9050" else "auto"

            val baseConfig = buildString {
                appendLine("SocksPort $socksPortConfig")
                appendLine("AvoidDiskWrites 0")
                appendLine("SafeSocks 1")
                appendLine("ClientOnly 1")
                appendLine("DormantCanceledByStartup 1")
                appendLine("LearnCircuitBuildTimeout 1")
                appendLine("CircuitBuildTimeout 60")

                when (bridgeType) {
                    BridgeType.NONE -> {
                        appendLine("UseBridges 0")
                    }
                    BridgeType.OBFS4 -> {
                        val port = transportPorts[IPtProxy.Obfs4]
                        if (port != null && port > 0) {
                            appendLine("UseBridges 1")
                            appendLine("ClientTransportPlugin obfs4 socks5 127.0.0.1:$port")
                            DEFAULT_OBFS4_BRIDGES.forEach { line ->
                                appendLine("Bridge $line")
                            }
                        } else {
                            appendLog("[WARN] obfs4 transport could not bind — falling back to Direct Tor")
                            appendLine("UseBridges 0")
                        }
                    }
                    BridgeType.SNOWFLAKE -> {
                        val port = transportPorts[IPtProxy.Snowflake]
                        if (port != null && port > 0) {
                            appendLine("UseBridges 1")
                            appendLine("ClientTransportPlugin snowflake socks5 127.0.0.1:$port")
                            DEFAULT_SNOWFLAKE_BRIDGES.forEach { line ->
                                appendLine("Bridge $line")
                            }
                        } else {
                            appendLog("[WARN] Snowflake transport could not bind — falling back to Direct Tor")
                            appendLine("UseBridges 0")
                        }
                    }
                    BridgeType.CUSTOM -> {
                        val cleaned = customLines.lines()
                            .map { it.trim() }
                            .filter { it.isNotEmpty() && !it.startsWith("#") }

                        val validBridges = cleaned.filter { line ->
                            val lower = line.lowercase()
                            when {
                                lower.contains("obfs4") -> transportPorts.containsKey(IPtProxy.Obfs4)
                                lower.contains("snowflake") -> transportPorts.containsKey(IPtProxy.Snowflake)
                                lower.contains("webtunnel") -> transportPorts.containsKey(IPtProxy.Webtunnel)
                                lower.contains("meek_lite") -> transportPorts.containsKey(IPtProxy.MeekLite)
                                else -> true
                            }
                        }

                        if (validBridges.isNotEmpty()) {
                            appendLine("UseBridges 1")
                            transportPorts.forEach { (transport, port) ->
                                appendLine("ClientTransportPlugin $transport socks5 127.0.0.1:$port")
                            }
                            validBridges.forEach { line ->
                                val normalized = if (line.startsWith("Bridge ", ignoreCase = true)) line else "Bridge $line"
                                appendLine(normalized)
                            }
                        } else {
                            if (cleaned.isNotEmpty()) {
                                appendLog("[WARN] Custom bridges had no active transport — using Direct Tor")
                            }
                            appendLine("UseBridges 0")
                        }
                    }
                }
            }
            torrcFile.writeText(baseConfig)
        } catch (e: Exception) {
            Log.w(TAG, "Could not write custom torrc, using TorService defaults", e)
        }
    }

    private fun registerReceiverIfNeeded() {
        if (statusReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(TorService.ACTION_STATUS)
            addAction(TorService.ACTION_ERROR)
        }
        ContextCompat.registerReceiver(
            context,
            statusReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        statusReceiverRegistered = true
    }

    private fun appendLog(line: String) {
        _torState.update { state ->
            state.copy(recentLogs = (state.recentLogs + line).takeLast(30))
        }
    }

    companion object {
        private const val TAG = "TorManager"

        private val DEFAULT_OBFS4_BRIDGES = listOf(
            "obfs4 192.95.36.142:443 CDF2E852BF539B82BD10E27E9115A31734E378C2 cert=qUVQ0srL1JI/vO6V6m/24anYXiJD3QP2HgzUKQtQ7GRqqUvs7P+tG43RtAqdhLOALP7DJQ iat-mode=1",
            "obfs4 193.11.166.194:27015 2D82C2E354D531A68469ADF7F878FA6060C6BACA cert=4TLQPJrTSaDffMK7Nbao6LC7G9OW/NHkUwIdjLSS3KYf0Nv4/nQiiI8dY2TcsQx01NniOg iat-mode=0",
            "obfs4 37.218.245.14:38224 D9A82D2F9C2F65A18407B1D2B764F130847F8B5D cert=bjRaMrr1BRiAW8IE9U5z27fQaYgOhX1UCmOpg2pFpoMvo6ZgQMzLsaTzzQNTlm7hNcb+Sg iat-mode=0",
            "obfs4 146.57.248.225:22 10A6CD36A537FCE513A322361547444B393989F0 cert=K1gDtDAIcUfeLqbstggjIw2rtgIKqdIhUlHp82XRqNSq/mtAjp1BIC9vHKJ2FAEpGssTPw iat-mode=0"
        )

        private val DEFAULT_SNOWFLAKE_BRIDGES = listOf(
            "snowflake 192.0.2.3:80 2B280B23E1107BB62ABFC40DDCC8824814F80A72 fingerprint=2B280B23E1107BB62ABFC40DDCC8824814F80A72 url=https://1098762253.rsc.cdn77.org/ fronts=www.cdn77.com,www.phpmyadmin.net ice=stun:stun.l.google.com:19302,stun:stun.antisip.com:3478 utls-imitate=hellorandomizedalpn",
            "snowflake 192.0.2.4:80 8838024498816A039FCBBAB14E6F40A0843051FA fingerprint=8838024498816A039FCBBAB14E6F40A0843051FA url=https://1098762253.rsc.cdn77.org/ fronts=www.cdn77.com,www.phpmyadmin.net ice=stun:stun.l.google.com:19302,stun:stun.antisip.com:3478 utls-imitate=hellorandomizedalpn"
        )
    }
}
