package com.jp.haxmacro

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.Toast
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

class BotService : Service() {
    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var vdisplay: VirtualDisplay? = null
    private var thread: HandlerThread? = null
    private var wm: WindowManager? = null
    private var overlay: Button? = null
    private var detector: Detector? = null
    private var brain: Brain? = null
    private val mainH = Handler(Looper.getMainLooper())

    @Volatile private var enabled = false
    private var screenW = 0
    private var screenH = 0
    private var lastProc = 0L
    private var missing = 0
    private var prevBall: Blob? = null
    private var prevMe: Blob? = null
    private var bvx = 0f
    private var bvy = 0f
    private var lastStatus = ""
    private var blue = false
    private var yellow = false
    private var dir = 1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (projection != null) return START_NOT_STICKY
        startFg()
        val code = intent?.getIntExtra("code", 0) ?: 0
        @Suppress("DEPRECATION")
        val data: Intent? = intent?.getParcelableExtra("data")
        if (data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        val t = HandlerThread("haxmacro")
        t.start()
        thread = t
        val hd = Handler(t.looper)

        val mpm = getSystemService(MediaProjectionManager::class.java)
        val mp = mpm.getMediaProjection(code, data)
        projection = mp
        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopSelf()
            }
        }, hd)

        val w0 = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        wm = w0
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        w0.defaultDisplay.getRealMetrics(dm)
        screenW = max(dm.widthPixels, dm.heightPixels)
        screenH = min(dm.widthPixels, dm.heightPixels)

        val scale = max(1, (screenW / 800f).roundToInt())
        val w = screenW / scale
        val h = screenH / scale
        detector = Detector(w, h)

        val rd = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        reader = rd
        vdisplay = mp.createVirtualDisplay(
            "haxmacro", w, h, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, rd.surface, null, hd
        )
        rd.setOnImageAvailableListener({ onFrame(it) }, hd)

        showOverlay()
        return START_NOT_STICKY
    }

    private fun startFg() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("haxmacro", "HaxMacro", NotificationManager.IMPORTANCE_LOW)
        )
        val n = Notification.Builder(this, "haxmacro")
            .setContentTitle("HaxMacro rodando")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, n)
        }
    }

    private fun showOverlay() {
        val b = Button(this)
        b.text = "BOT: OFF"
        b.textSize = 11f
        b.setOnClickListener { toggle() }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = 20
        lp.y = 200
        wm?.addView(b, lp)
        overlay = b
        lastStatus = "BOT: OFF"
    }

    private fun setStatus(s: String) {
        if (s == lastStatus) return
        lastStatus = s
        mainH.post { overlay?.text = s }
    }

    private fun toggle() {
        val svc = MacroAccessibilityService.instance
        if (!enabled) {
            if (svc == null) {
                Toast.makeText(this, "Ative o HaxMacro em Acessibilidade", Toast.LENGTH_LONG).show()
                return
            }
            blue = Config.blueTeam(this)
            yellow = Config.yellowBall(this)
            dir = if (Config.attackRight(this)) 1 else -1
            val d = svc.driver
            d.joyX = Config.JOY_CX * screenW
            d.joyY = Config.JOY_CY * screenH
            d.joyRad = Config.JOY_R * screenW
            d.kickX = Config.KICK_CX * screenW
            d.kickY = Config.KICK_CY * screenH
            brain = Brain(dir)
            missing = 0
            prevBall = null
            prevMe = null
            bvx = 0f
            bvy = 0f
            enabled = true
            setStatus("ON ...")
        } else {
            enabled = false
            MacroAccessibilityService.instance?.driver?.release()
            setStatus("BOT: OFF")
        }
    }

    private fun onFrame(r: ImageReader) {
        val img = r.acquireLatestImage() ?: return
        try {
            val now = SystemClock.uptimeMillis()
            if (!enabled || now - lastProc < 20) return
            val dt = (now - lastProc).coerceAtLeast(1L).toFloat()
            lastProc = now
            val drv = MacroAccessibilityService.instance?.driver ?: return
            val det = detector ?: return
            val br = brain ?: return
            val plane = img.planes[0]
            det.run(plane.buffer, plane.rowStride, blue, yellow)

            val pm = prevMe
            val me = if (pm == null) det.team.maxByOrNull { it.area }
            else det.team.minByOrNull { hypot(it.cx - pm.cx, it.cy - pm.cy) }
            val pb = prevBall
            val ball = if (pb == null) det.ball.maxByOrNull { it.area }
            else det.ball.minByOrNull { hypot(it.cx - pb.cx, it.cy - pb.cy) }

            if (me == null || ball == null) {
                if (++missing > 12) {
                    drv.release()
                    prevMe = null
                    prevBall = null
                    bvx = 0f
                    bvy = 0f
                }
                setStatus(
                    if (me == null && ball == null) "ON sem ambos"
                    else if (ball == null) "ON sem bola" else "ON sem jogador"
                )
                return
            }
            missing = 0

            if (pb != null) {
                bvx = bvx * 0.6f + ((ball.cx - pb.cx) / dt) * 0.4f
                bvy = bvy * 0.6f + ((ball.cy - pb.cy) / dt) * 0.4f
            }
            prevMe = me
            prevBall = ball

            val lead = 120f
            val aimX = ball.cx + (bvx * lead).coerceIn(-30f, 30f)
            val aimY = ball.cy + (bvy * lead).coerceIn(-30f, 30f)

            val rp = (sqrt(me.area / PI.toFloat()) + 1.5f).coerceIn(5f, 22f)
            val rb = (sqrt(ball.area / PI.toFloat()) + 1.5f).coerceIn(3f, 14f)
            val c = br.decide(me.cx, me.cy, ball.cx, ball.cy, aimX, aimY, rp, rb)
            drv.drive(c.dx, c.dy, c.kick)
            setStatus("ON ✓")
        } finally {
            img.close()
        }
    }

    override fun onDestroy() {
        enabled = false
        MacroAccessibilityService.instance?.driver?.release()
        overlay?.let { try { wm?.removeView(it) } catch (e: Exception) {} }
        vdisplay?.release()
        reader?.close()
        projection?.stop()
        thread?.quitSafely()
        super.onDestroy()
    }
}
