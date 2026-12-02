package com.example.tor

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.prefs.BridgeType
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
import net.freehaven.tor.control.RawEventListener
import net.freehaven.tor.control.TorControlConnection
import org.torproject.jni.TorService
import java.io.File

class TorManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _torState = MutableStateFlow(TorUiState())
    val torState: StateFlow<TorUiState> = _torState.asStateFlow()

    private var torService: TorService? = null
    private var controlConnection: TorControlConnection? = null
    private var isBound = false
    private var controlJob: Job? = null
    private var statusReceiverRegistered = false

    private var activeBridgeType: BridgeType = BridgeType.NONE
    private var activeCustomBridges: String = ""

    private val bootstrapProgressRegex = Regex("""PROGRESS=(\d+)""")
    private val bootstrapSummaryRegex = Regex("""SUMMARY="([^"]+)"""")

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action != TorService.ACTION_STATUS) return
            val statusStr = intent.getStringExtra(TorService.EXTRA_STATUS) ?: return
            when (statusStr) {
                TorService.STATUS_ON -> {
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
                    scope.launch(Dispatchers.IO) { refreshCircuitsInternal() }
                }
                TorService.STATUS_STARTING -> {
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
                        it.copy(bootstrapSummary = "Stopping Tor daemon...")
                    }
                }
                TorService.STATUS_OFF -> {
                    _torState.update {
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
                if (data.contains("BUILT") || data.contains("CLOSED") || data.contains("FAILED")) {
                    scope.launch(Dispatchers.IO) { refreshCircuitsInternal() }
                }
            }
            "NOTICE", "WARN", "ERR" -> {
                appendLog("[$keyword] $data")
            }
        }
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as? TorService.LocalBinder ?: return
            torService = binder.service
            isBound = true
            startControlPortMonitor()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            torService = null
            controlConnection = null
            isBound = false
        }
    }

    fun configureBridges(bridgeType: BridgeType, customLines: String) {
        activeBridgeType = bridgeType
        activeCustomBridges = customLines
    }

    fun connect(bridgeType: BridgeType = activeBridgeType, customLines: String = activeCustomBridges) {
        activeBridgeType = bridgeType
        activeCustomBridges = customLines

        if (_torState.value.status == TorConnectionStatus.BOOTSTRAPPING ||
            _torState.value.status == TorConnectionStatus.CONNECTED
        ) {
            return
        }

        registerReceiverIfNeeded()
        writeTorrcConfiguration(bridgeType, customLines)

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
            runCatching { context.startService(intent) }
            if (!isBound) {
                context.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
            }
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

    fun disconnect() {
        controlJob?.cancel()
        controlJob = null
        try {
            controlConnection?.let {
                runCatching { it.removeRawEventListener(rawEventListener) }
            }
        } catch (_: Exception) {}
        controlConnection = null

        if (isBound) {
            runCatching { context.unbindService(serviceConnection) }
            isBound = false
        }
        runCatching { context.stopService(Intent(context, TorService::class.java)) }
        runCatching { context.stopService(Intent(context, AnomahTorService::class.java)) }

        _torState.update {
            TorUiState(
                status = TorConnectionStatus.DISCONNECTED,
                bootstrapProgress = 0,
                bootstrapSummary = "Disconnected from Tor network"
            )
        }
    }

    suspend fun requestNewIdentity(): Boolean = withContext(Dispatchers.IO) {
        val conn = controlConnection ?: return@withContext false
        return@withContext try {
            conn.signal("NEWNYM")
            appendLog("[CONTROL] SIGNAL NEWNYM issued — rotating circuits")
            delay(450)
            refreshCircuitsInternal()
            true
        } catch (e: Exception) {
            Log.e(TAG, "NEWNYM signal failed", e)
            false
        }
    }

    suspend fun refreshCircuits() = withContext(Dispatchers.IO) {
        refreshCircuitsInternal()
    }

    private fun startControlPortMonitor() {
        controlJob?.cancel()
        controlJob = scope.launch(Dispatchers.IO) {
            var attempts = 0
            var conn: TorControlConnection? = null
            while (isActive && attempts < 60) {
                conn = runCatching { torService?.torControlConnection }.getOrNull()
                if (conn != null) break
                attempts++
                delay(300)
            }

            if (conn == null) {
                _torState.update {
                    it.copy(
                        status = TorConnectionStatus.ERROR,
                        errorMessage = "Timed out connecting to Tor control port"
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

            // Poll bootstrap-phase and socks-listeners until 100% connected
            while (isActive) {
                val bootstrapInfo = runCatching { conn.getInfo("status/bootstrap-phase") }.getOrNull()
                if (bootstrapInfo != null) {
                    parseStatusClientEvent(bootstrapInfo)
                }
                val portNow = resolveSocksPort()
                if (portNow > 0 && portNow != _torState.value.socksPort) {
                    _torState.update { it.copy(socksPort = portNow) }
                }
                if (_torState.value.status == TorConnectionStatus.CONNECTED) {
                    refreshCircuitsInternal()
                    break
                }
                delay(750)
            }
        }
    }

    private fun parseStatusClientEvent(data: String) {
        if (!data.contains("BOOTSTRAP")) return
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

    private fun refreshCircuitsInternal() {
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
        val ns = runCatching { conn.getInfo("ns/id/$cleanFp") }.getOrNull() ?: return "Tor Relay"
        val rLine = ns.lines().firstOrNull { it.startsWith("r ") } ?: return "Tor Relay"
        val tokens = rLine.split(" ")
        val ip = tokens.getOrNull(6)
        return ip ?: "Tor Relay"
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

    private fun writeTorrcConfiguration(bridgeType: BridgeType, customLines: String) {
        try {
            val torrcFile = runCatching { TorService.getTorrc(context) }.getOrNull()
                ?: File(context.filesDir, "torrc")
            torrcFile.parentFile?.mkdirs()

            val baseConfig = buildString {
                appendLine("SocksPort 9050")
                appendLine("ControlPort auto")
                appendLine("AvoidDiskWrites 1")
                appendLine("SafeSocks 1")
                appendLine("ClientOnly 1")
                when (bridgeType) {
                    BridgeType.NONE -> {
                        appendLine("UseBridges 0")
                    }
                    BridgeType.OBFS4 -> {
                        appendLine("UseBridges 1")
                        appendLine("# Built-in obfs4 bridge preset")
                        appendLine("Bridge obfs4 192.95.36.142:443 CDF2E852BF539B82BD10E27E9115A31734E378C2 cert=qUVQ0srL1JI/vO6V6m/24anYXiJD3QP2HgzUKQtQ7GRqqUvs7P+tG43RtAqdhLOALP7DJQ iat-mode=1")
                    }
                    BridgeType.SNOWFLAKE -> {
                        appendLine("UseBridges 1")
                        appendLine("# Snowflake bridge fallback")
                        appendLine("Bridge snowflake 192.0.2.3:80 2B280B23E1107BB62ABFC40DDCC8824814F80A72")
                    }
                    BridgeType.CUSTOM -> {
                        val cleaned = customLines.lines()
                            .map { it.trim() }
                            .filter { it.isNotEmpty() && !it.startsWith("#") }
                        if (cleaned.isNotEmpty()) {
                            appendLine("UseBridges 1")
                            cleaned.forEach { line ->
                                val normalized = if (line.startsWith("Bridge ", ignoreCase = true)) line else "Bridge $line"
                                appendLine(normalized)
                            }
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
        val filter = IntentFilter(TorService.ACTION_STATUS)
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
    }
}
