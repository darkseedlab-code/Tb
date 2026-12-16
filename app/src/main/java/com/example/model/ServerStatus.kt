package com.example.model

data class ServerStatus(
    val isRunning: Boolean = false,
    val port: Int = 8765,
    val localAddress: String = "127.0.0.1",
    val wifiAddress: String? = null,
    val totalRequestsReceived: Long = 0,
    val lastCommandTime: Long? = null,
    val errorMessage: String? = null
) {
    val termuxUrl: String get() = "http://127.0.0.1:$port"
    val lanUrl: String? get() = wifiAddress?.let { "http://$it:$port" }
}
