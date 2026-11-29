package com.jp.haxmacro

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.GestureDescription.StrokeDescription
import android.content.Intent
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent

class MacroAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile
        var instance: MacroAccessibilityService? = null
    }

    lateinit var driver: Driver

    override fun onServiceConnected() {
        driver = Driver(this)
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        if (::driver.isInitialized) driver.release()
        instance = null
        return super.onUnbind(intent)
    }
}

class Driver(private val svc: AccessibilityService) {
    private val main = Handler(Looper.getMainLooper())
    private val dur = 50L

    var joyX = 0f
    var joyY = 0f
    var joyRad = 1f
    var kickX = 0f
    var kickY = 0f

    @Volatile private var wantActive = false
    @Volatile private var wantDx = 0f
    @Volatile private var wantDy = 0f
    @Volatile private var wantKick = false
    @Volatile private var lastCmd = 0L

    private var stroke: StrokeDescription? = null
    private var curX = 0f
    private var curY = 0f
    private var busy = false
    private var busySince = 0L
    private var gen = 0

    fun drive(dx: Float, dy: Float, kick: Boolean) {
        wantDx = dx
        wantDy = dy
        wantActive = dx != 0f || dy != 0f
        wantKick = kick
        lastCmd = SystemClock.uptimeMillis()
        main.post { pump() }
    }

    fun release() {
        wantActive = false
        wantKick = false
        main.post { pump() }
    }

    private fun pump() {
        if (busy) {
            if (SystemClock.uptimeMillis() - busySince > 250) {
                busy = false
                stroke = null
            } else {
                return
            }
        }
        if (SystemClock.uptimeMillis() - lastCmd > 400) {
            wantActive = false
            wantKick = false
        }
        val active = wantActive
        val kick = wantKick
        val prev = stroke
        if (!active && prev == null && !kick) return

        val tx: Float
        val ty: Float
        if (active) {
            tx = joyX + wantDx * joyRad
            ty = joyY + wantDy * joyRad
        } else if (prev != null) {
            tx = curX
            ty = curY
        } else {
            tx = joyX
            ty = joyY
        }

        val builder = GestureDescription.Builder()
        var next: StrokeDescription? = null
        if (active || prev != null) {
            val path = Path()
            if (prev == null) {
                path.moveTo(joyX, joyY)
                path.lineTo(tx, ty)
                next = StrokeDescription(path, 0, dur, active)
            } else {
                path.moveTo(curX, curY)
                if (active) path.lineTo(tx, ty)
                next = prev.continueStroke(path, 0, dur, active)
            }
            builder.addStroke(next!!)
        }
        if (kick) {
            val kp = Path()
            kp.moveTo(kickX, kickY)
            builder.addStroke(StrokeDescription(kp, 0, 40, false))
        }

        busy = true
        busySince = SystemClock.uptimeMillis()
        val myGen = ++gen
        val sent = svc.dispatchGesture(builder.build(), object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                if (myGen != gen) return
                stroke = if (active) next else null
                if (active) { curX = tx; curY = ty }
                busy = false
                main.post { pump() }
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                if (myGen != gen) return
                stroke = null
                busy = false
                main.postDelayed({ pump() }, 20)
            }
        }, main)
        if (!sent) {
            busy = false
            stroke = null
        }
    }
}
