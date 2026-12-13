package com.devqissy.vsky.service

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.StringRes
import com.devqissy.vsky.MainActivity
import com.devqissy.vsky.R
import com.devqissy.vsky.VSkyApp
import com.devqissy.vsky.model.ConnectionMode
import com.devqissy.vsky.util.LocaleHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class VSkyTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observeJob: Job? = null

    private fun str(@StringRes id: Int): String =
        LocaleHelper.applyLocale(this).getString(id)

    override fun onTileAdded() {
        super.onTileAdded()
        updateTile(VpnStateHolder.state.value)
    }

    override fun onStartListening() {
        super.onStartListening()
        updateTile(VpnStateHolder.state.value)
        observeJob?.cancel()
        observeJob = scope.launch {
            VpnStateHolder.state.collectLatest { state ->
                updateTile(state)
            }
        }
    }

    override fun onStopListening() {
        observeJob?.cancel()
        observeJob = null
        super.onStopListening()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        val status = VpnStateHolder.state.value.status
        if (status == VpnConnectionState.CONNECTED ||
            status == VpnConnectionState.CONNECTING ||
            status == VpnConnectionState.SWITCHING
        ) {
            VSkyVpnService.disconnect(this)
            return
        }

        val repo = VSkyApp.instance.repository
        val mode = repo.settings.value.connectionMode

        if (VpnService.prepare(this) != null) {
            openMainActivity(autoConnect = true)
            return
        }

        if (mode == ConnectionMode.FREE) {
            VSkyVpnService.connectFree(this)
        } else {
            val selected = repo.getSelectedExclusiveProfile()
            if (selected != null) {
                VSkyVpnService.connect(this, selected.id)
            } else {
                openMainActivity(autoConnect = false)
            }
        }
    }

    private fun openMainActivity(autoConnect: Boolean) {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (autoConnect) putExtra(MainActivity.EXTRA_AUTO_CONNECT, true)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                1001,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun updateTile(state: VpnRuntimeState) {
        val tile = qsTile ?: return
        tile.label = str(R.string.brand_name)

        when (state.status) {
            VpnConnectionState.CONNECTED -> {
                tile.state = Tile.STATE_ACTIVE
                tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_connected)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = state.activeProfileName.ifBlank { str(R.string.tile_connected) }
                }
            }
            VpnConnectionState.CONNECTING, VpnConnectionState.SWITCHING -> {
                tile.state = Tile.STATE_ACTIVE
                tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_connected)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = str(R.string.tile_connecting)
                }
            }
            VpnConnectionState.DISCONNECTED, VpnConnectionState.ERROR -> {
                tile.state = Tile.STATE_INACTIVE
                tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_disconnected)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = str(R.string.tile_disconnected)
                }
            }
        }
        tile.updateTile()
    }

    companion object {
        fun requestUpdate(context: Context) {
            runCatching {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, VSkyTileService::class.java)
                )
            }
        }
    }
}
