package com.aura.agent

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var tvServiceState: TextView
    private lateinit var tvSolarInfo: TextView
    private lateinit var tvPermSummary: TextView
    private lateinit var btnToggleService: Button
    private lateinit var btnPermissions: Button
    private lateinit var btnTestVoice: Button
    private lateinit var btnOpenWeb: Button
    private lateinit var switchDirect: Switch
    private lateinit var switchBoot: Switch
    private lateinit var spinnerLang: Spinner

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        updateUi()
        Toast.makeText(this, "Permissions updated", Toast.LENGTH_SHORT).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvServiceState = findViewById(R.id.tvServiceState)
        tvSolarInfo = findViewById(R.id.tvSolarInfo)
        tvPermSummary = findViewById(R.id.tvPermSummary)
        btnToggleService = findViewById(R.id.btnToggleService)
        btnPermissions = findViewById(R.id.btnPermissions)
        btnTestVoice = findViewById(R.id.btnTestVoice)
        btnOpenWeb = findViewById(R.id.btnOpenWeb)
        switchDirect = findViewById(R.id.switchDirectActions)
        switchBoot = findViewById(R.id.switchAutoBoot)
        spinnerLang = findViewById(R.id.spinnerLang)

        val langLabels = listOf("Auto (Hindi + EN)", "हिन्दी (Hindi)", "Hinglish", "English")
        val langValues = listOf("auto", "hi-IN", "hinglish", "en-IN")
        spinnerLang.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, langLabels)
        val currentIdx = langValues.indexOf(AuraPrefs.getLanguage(this)).coerceAtLeast(0)
        spinnerLang.setSelection(currentIdx)
        spinnerLang.setOnItemSelectedListener(SimpleItemSelectedListener { pos ->
            AuraPrefs.setLanguage(this, langValues[pos])
        })

        switchDirect.isChecked = AuraPrefs.isDirectActionsEnabled(this)
        switchDirect.setOnCheckedChangeListener { _, checked ->
            AuraPrefs.setDirectActionsEnabled(this, checked)
        }

        switchBoot.isChecked = AuraPrefs.isAutoBootEnabled(this)
        switchBoot.setOnCheckedChangeListener { _, checked ->
            AuraPrefs.setAutoBootEnabled(this, checked)
        }

        btnPermissions.setOnClickListener { requestAllPermissions() }

        btnToggleService.setOnClickListener {
            if (AuraWakeService.isRunning) {
                AuraPrefs.setServiceEnabled(this, false)
                stopService(Intent(this, AuraWakeService::class.java))
            } else {
                if (!hasMicPermission()) {
                    requestAllPermissions()
                    return@setOnClickListener
                }
                AuraPrefs.setServiceEnabled(this, true)
                ContextCompat.startForegroundService(this, Intent(this, AuraWakeService::class.java))
            }
            window.decorView.postDelayed({ updateUi() }, 300)
        }

        btnTestVoice.setOnClickListener {
            if (!hasMicPermission()) {
                requestAllPermissions()
                return@setOnClickListener
            }
            startActivity(Intent(this, LockScreenVoiceActivity::class.java))
        }

        btnOpenWeb.setOnClickListener {
            CommandProcessor.openWebDashboard(this)
        }
    }

    override fun onResume() {
        super.onResume()
        updateUi()
    }

    private fun requiredPermissions(): Array<String> {
        val list = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.SEND_SMS,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        return list.toTypedArray()
    }

    private fun requestAllPermissions() {
        permLauncher.launch(requiredPermissions())
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun updateUi() {
        val running = AuraWakeService.isRunning
        tvServiceState.text = if (running) {
            "ON · Lock screen icon active · Say “Hello Aura”"
        } else {
            "OFF · Tap Start to enable lock-screen icon & voice"
        }
        btnToggleService.text = if (running) "Stop “Hello Aura” Service" else "Start “Hello Aura” Service"

        val missing = requiredPermissions().count {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        tvPermSummary.text = if (missing == 0) {
            "All permissions granted (Mic, Call, SMS, Contacts, Location)"
        } else {
            "$missing permission(s) needed — tap Grant Permissions below"
        }

        val loc = CommandProcessor.getLastLocation(this)
        tvSolarInfo.text = if (loc != null) {
            val s = SolarCalculator.calculate(loc.first, loc.second)
            "Sunrise ${s.sunriseText}  ·  Sunset ${s.sunsetText}"
        } else {
            "Grant location permission for offline sunrise & sunset times"
        }
    }
}

private class SimpleItemSelectedListener(
    val onPick: (Int) -> Unit
) : android.widget.AdapterView.OnItemSelectedListener {
    override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, pos: Int, id: Long) {
        onPick(pos)
    }
    override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
}
