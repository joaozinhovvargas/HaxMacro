package com.jp.haxmacro

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        val p = Config.prefs(this)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(40, 40, 40, 40)

        fun label(t: String) {
            val tv = TextView(this)
            tv.text = t
            tv.textSize = 16f
            tv.setPadding(0, 24, 0, 8)
            root.addView(tv)
        }

        fun button(t: String, f: () -> Unit) {
            val b = Button(this)
            b.text = t
            b.setOnClickListener { f() }
            root.addView(b)
        }

        fun choice(title: String, optA: String, optB: String, key: String) {
            label(title)
            val ida = View.generateViewId()
            val idb = View.generateViewId()
            val g = RadioGroup(this)
            g.orientation = RadioGroup.HORIZONTAL
            val ra = RadioButton(this)
            ra.text = optA
            ra.id = ida
            val rb = RadioButton(this)
            rb.text = optB
            rb.id = idb
            g.addView(ra)
            g.addView(rb)
            g.check(if (p.getBoolean(key, false)) idb else ida)
            g.setOnCheckedChangeListener { _, id -> p.edit().putBoolean(key, id == idb).apply() }
            root.addView(g)
        }

        label("HaxMacro: bot que persegue e toma a bola no Hax Boost")
        choice("Meu time", "Vermelho", "Azul", "blue")
        choice("Atacar para", "Direita →", "Esquerda ←", "left")
        choice("Cor da bola", "Branca", "Amarela", "yellow")

        label("Passos")
        button("1) Permitir sobreposição") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        button("2) Ativar acessibilidade") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        button("3) Iniciar (permitir captura de tela)") {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Faça o passo 1 primeiro", Toast.LENGTH_LONG).show()
            } else {
                val m = getSystemService(MediaProjectionManager::class.java)
                startActivityForResult(m.createScreenCaptureIntent(), 100)
            }
        }
        button("Parar") { stopService(Intent(this, BotService::class.java)) }

        status = TextView(this)
        status.setPadding(0, 32, 0, 0)
        root.addView(status)

        val sv = ScrollView(this)
        sv.addView(root)
        setContentView(sv)
    }

    override fun onResume() {
        super.onResume()
        val ov = if (Settings.canDrawOverlays(this)) "ok" else "falta"
        val ac = if (MacroAccessibilityService.instance != null) "ativa" else "falta"
        status.text = "Sobreposição: $ov\nAcessibilidade: $ac"
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 100 && resultCode == RESULT_OK && data != null) {
            val i = Intent(this, BotService::class.java)
            i.putExtra("code", resultCode)
            i.putExtra("data", data)
            startForegroundService(i)
            Toast.makeText(this, "Abra o Hax Boost e toque em BOT: OFF", Toast.LENGTH_LONG).show()
        }
    }
}
