package com.haxmacro

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val REQ_CAPTURE = 1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
        }
        root.addView(TextView(this).apply {
            text = "HaxMacro - Mira da bola"
            textSize = 22f
            gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = "1) Permissao de overlay\n2) Iniciar mira e aceitar a captura de tela\n3) Abrir o Hax Boost"
            setPadding(0, 32, 0, 32)
        })
        root.addView(Button(this).apply {
            text = "1) Permissao de overlay"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")))
            }
        })
        root.addView(Button(this).apply {
            text = "2) Iniciar mira"
            setOnClickListener { startAim() }
        })
        root.addView(Button(this).apply {
            text = "Parar mira"
            setOnClickListener { stopService(Intent(this@MainActivity, AimService::class.java)) }
        })
        setContentView(root)
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 0)
        }
    }

    private fun startAim() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "De a permissao de overlay primeiro", Toast.LENGTH_LONG).show()
            return
        }
        val mpm = getSystemService(MediaProjectionManager::class.java)
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_CAPTURE && resultCode == RESULT_OK && data != null) {
            startForegroundService(
                Intent(this, AimService::class.java)
                    .putExtra("code", resultCode)
                    .putExtra("data", data)
            )
            Toast.makeText(this, "Mira ativa. Abra o Hax Boost.", Toast.LENGTH_LONG).show()
        }
    }
}
