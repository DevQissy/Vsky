package com.devqissy.vsky.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class VpnConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    SWITCHING,
    ERROR
}

data class VpnRuntimeState(
    val status: VpnConnectionState = VpnConnectionState.DISCONNECTED,
    val activeProfileId: String? = null,
    val activeProfileName: String = "",
    val activeProtocol: String = "",
    val activeNetwork: String = "",
    val activeSecurity: String = "",
    val activeServerAddress: String = "",
    val activeServerPort: Int = 0,
    val isFreeConnection: Boolean = false,
    val freeStandbyCount: Int = 0,
    val resolvedServerIp: String = "",
    val usedCleanIp: Boolean = false,
    val activeDpiMode: String = "",
    val connectedSinceMs: Long = 0L,
    val uplinkBps: Long = 0L,
    val downlinkBps: Long = 0L,
    val totalUpBytes: Long = 0L,
    val totalDownBytes: Long = 0L,
    val activeRealPingMs: Long = -1L,
    val lastSpeedMbps: Double = -1.0,
    val coreVersion: String = "",
    val errorMessage: String? = null
)

object VpnStateHolder {
    private val _state = MutableStateFlow(VpnRuntimeState())
    val state: StateFlow<VpnRuntimeState> = _state.asStateFlow()

    fun update(transform: (VpnRuntimeState) -> VpnRuntimeState) {
        _state.update(transform)
    }

    fun resetDisconnected(errorMessage: String? = null) {
        _state.update {
            it.copy(
                status = if (errorMessage != null) VpnConnectionState.ERROR else VpnConnectionState.DISCONNECTED,
                connectedSinceMs = 0L,
                uplinkBps = 0L,
                downlinkBps = 0L,
                totalUpBytes = 0L,
                totalDownBytes = 0L,
                activeRealPingMs = -1L,
                lastSpeedMbps = -1.0,
                usedCleanIp = false,
                activeDpiMode = "",
                freeStandbyCount = 0,
                errorMessage = errorMessage
            )
        }
    }
}
