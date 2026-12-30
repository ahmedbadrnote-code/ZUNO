package com.ahmedbadr.myai

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi

@RequiresApi(Build.VERSION_CODES.N)
class ZunoQuickSettingsTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "ZUNO"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = "Open chat"
            }
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            action = ACTION_LAUNCH_FROM_QUICK_TILE
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                REQUEST_CODE_LAUNCH,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(launchIntent)
        }
    }

    companion object {
        const val ACTION_LAUNCH_FROM_QUICK_TILE =
            "com.ahmedbadr.myai.action.LAUNCH_FROM_QUICK_TILE"
        private const val REQUEST_CODE_LAUNCH = 4101
    }
}

object QuickSettingsTileManager {

    fun isSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        sdkInt >= Build.VERSION_CODES.N

    fun componentName(context: Context): ComponentName =
        ComponentName(context.applicationContext, ZunoQuickSettingsTileService::class.java)

    internal fun shouldResetQuickTileComponentState(currentState: Int): Boolean =
        currentState == PackageManager.COMPONENT_ENABLED_STATE_DISABLED

    fun ensureEnabled(context: Context) {
        if (!isSupported()) return
        runCatching {
            val pm = context.applicationContext.packageManager
            val component = componentName(context)
            val currentState = pm.getComponentEnabledSetting(component)
            if (shouldResetQuickTileComponentState(currentState)) {
                pm.setComponentEnabledSetting(
                    component,
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                    PackageManager.DONT_KILL_APP
                )
            }
        }
    }
}
