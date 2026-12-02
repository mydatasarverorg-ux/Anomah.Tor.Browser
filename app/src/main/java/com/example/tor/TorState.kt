package com.example.tor

enum class TorConnectionStatus {
    DISCONNECTED,
    BOOTSTRAPPING,
    CONNECTED,
    ERROR
}

data class TorCircuitNode(
    val fingerprint: String,
    val nickname: String,
    val role: String,
    val addressInfo: String
)

data class TorCircuitInfo(
    val circuitId: String,
    val status: String,
    val nodes: List<TorCircuitNode>
)

data class TorUiState(
    val status: TorConnectionStatus = TorConnectionStatus.DISCONNECTED,
    val bootstrapProgress: Int = 0,
    val bootstrapSummary: String = "Ready to connect to the Tor network",
    val socksPort: Int = 9050,
    val torVersion: String = "",
    val activeCircuits: List<TorCircuitInfo> = emptyList(),
    val primaryCircuit: TorCircuitInfo? = null,
    val errorMessage: String? = null,
    val recentLogs: List<String> = emptyList()
)
