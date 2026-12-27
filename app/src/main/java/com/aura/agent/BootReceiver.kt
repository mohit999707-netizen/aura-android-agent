package com.aura.agent

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED &&
            AuraPrefs.isServiceEnabled(context) &&
            AuraPrefs.isAutoBootEnabled(context)
        ) {
            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasMic) {
                val svc = Intent(context, AuraWakeService::class.java)
                runCatching { ContextCompat.startForegroundService(context, svc) }
            }
        }
    }
}
