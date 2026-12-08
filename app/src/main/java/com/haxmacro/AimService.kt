package com.haxmacro

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.*
import android.hardware.display.DisplayManager
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.util.DisplayMetrics
import android.view.*
import kotlin.math.*

class AimService : Service() {

    companion object {
        const val SCALE = 3
        const val WHITE = 235
        const val DAMP = 0.99f
        const val BOUNCE = 0.5f
        // Limites do campo (fracao da tela) - AJUSTE
        const val FL = 0.05f; const val FT = 0.10f
        const val FR = 0.95f; const val FB = 0.92f
    }

    private lateinit var wm: WindowManager
    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var overlay: AimView? = null
    private val thread = HandlerThread("aim").apply { start() }
    private val handler = Handler(thread.looper)

    private var sw = 0; private var sh = 0
    private var mask = BooleanArray(0)
    private var tmp = BooleanArray(0)
    private var lab = IntArray(0)
    private var queue = IntArray(0)

    private val hx = FloatArray(6); private val hy = FloatArray(6); private val ht = LongArray(6)
    private var hn = 0
    private var vx = 0f; private var vy = 0f
    private var lastSeen = 0L

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val code = intent?.getIntExtra("code", 0) ?: 0
        val data = intent?.getParcelableExtra<Intent>("data") ?: return START_NOT_STICKY

        val ch = "aim"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(ch, "Mira", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, ch).setContentTitle("Mira ativa")
            .setSmallIcon(android.R.drawable.ic_menu_compass).build()
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(1, n)

        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dm = DisplayMetrics(); @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(dm)
        sw = dm.widthPixels; sh = dm.heightPixels

        overlay = AimView(this)
        wm.addView(overlay, WindowManager.LayoutParams(
            -1, -1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT))

        val mpm = getSystemService(MediaProjectionManager::class.java)
        projection = mpm.getMediaProjection(code, data).also {
            it.registerCallback(object : MediaProjection.Callback() {}, handler)
        }
        val w = sw / SCALE; val h = sh / SCALE
        reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        projection!!.createVirtualDisplay("aim", w, h, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader!!.surface, null, handler)
        reader!!.setOnImageAvailableListener({ r ->
            val img = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            try { onFrame(img) } finally { img.close() }
        }, handler)
        return START_NOT_STICKY
    }

    private fun onFrame(img: Image) {
        val now = SystemClock.uptimeMillis()
        val p = detect(img)
        if (p == null) {
            if (now - lastSeen > 300) { hn = 0; overlay?.setPath(null) }
            return
        }
        lastSeen = now
        if (hn == hx.size) { for (i in 1 until hn) { hx[i-1]=hx[i]; hy[i-1]=hy[i]; ht[i-1]=ht[i] }; hn-- }
        hx[hn] = p.x; hy[hn] = p.y; ht[hn] = now; hn++

        var j = 0
        while (j < hn - 1 && now - ht[j] > 160) j++
        val dt = (now - ht[j]) / 1000f
        if (hn >= 2 && dt >= 0.05f) {
            val nvx = (p.x - hx[j]) / dt; val nvy = (p.y - hy[j]) / dt
            vx = 0.5f * vx + 0.5f * nvx; vy = 0.5f * vy + 0.5f * nvy
        }
        overlay?.setPath(predict(p.x, p.y, vx, vy))
    }

    private fun predict(x0: Float, y0: Float, vx0: Float, vy0: Float): FloatArray? {
        if (hypot(vx0, vy0) < 60f) return null
        val l = sw * FL; val r = sw * FR; val t = sh * FT; val b = sh * FB
        var x = x0; var y = y0; var vx = vx0; var vy = vy0
        val dt = 1f / 60f
        val out = ArrayList<Float>(); out.add(x); out.add(y)
        for (i in 0 until 120) {
            x += vx * dt; y += vy * dt
            vx *= DAMP; vy *= DAMP
            if (x < l) { x = l + (l - x); vx = -vx * BOUNCE } else if (x > r) { x = r - (x - r); vx = -vx * BOUNCE }
            if (y < t) { y = t + (t - y); vy = -vy * BOUNCE } else if (y > b) { y = b - (y - b); vy = -vy * BOUNCE }
            if (i % 3 == 0) { out.add(x); out.add(y) }
            if (hypot(vx, vy) < 20f) break
        }
        return out.toFloatArray()
    }

    private fun detect(img: Image): PointF? {
        val pl = img.planes[0]; val buf = pl.buffer
        val rs = pl.rowStride; val ps = pl.pixelStride
        val w = img.width; val h = img.height
        if (mask.size != w * h) {
            mask = BooleanArray(w * h); tmp = BooleanArray(w * h)
            lab = IntArray(w * h); queue = IntArray(w * h)
        }
        for (y in 0 until h) {
            val row = y * rs
            for (x in 0 until w) {
                val o = row + x * ps
                mask[y * w + x] = (buf.get(o).toInt() and 255) >= WHITE &&
                        (buf.get(o + 1).toInt() and 255) >= WHITE &&
                        (buf.get(o + 2).toInt() and 255) >= WHITE
            }
        }
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            tmp[i] = x > 0 && x < w - 1 && mask[i] && mask[i - 1] && mask[i + 1]
        }
        java.util.Arrays.fill(lab, 0)
        java.util.Arrays.fill(mask, false)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            mask[i] = tmp[i] && tmp[i - w] && tmp[i + w]
        }
        var best: PointF? = null; var bestArea = 0
        for (s in 0 until w * h) {
            if (!mask[s] || lab[s] != 0) continue
            var qh = 0; var qt = 0; queue[qt++] = s; lab[s] = 1
            var area = 0; var sx = 0L; var sy = 0L
            var minX = w; var maxX = 0; var minY = h; var maxY = 0
            while (qh < qt) {
                val c = queue[qh++]; val cx = c % w; val cy = c / w
                area++; sx += cx; sy += cy
                if (cx < minX) minX = cx
                if (cx > maxX) maxX = cx
                if (cy < minY) minY = cy
                if (cy > maxY) maxY = cy
                if (cx > 0 && mask[c-1] && lab[c-1]==0) { lab[c-1]=1; queue[qt++]=c-1 }
                if (cx < w-1 && mask[c+1] && lab[c+1]==0) { lab[c+1]=1; queue[qt++]=c+1 }
                if (cy > 0 && mask[c-w] && lab[c-w]==0) { lab[c-w]=1; queue[qt++]=c-w }
                if (cy < h-1 && mask[c+w] && lab[c+w]==0) { lab[c+w]=1; queue[qt++]=c+w }
            }
            val bw = maxX - minX + 1; val bh = maxY - minY + 1
            val ratio = bw.toFloat() / bh
            val fill = area.toFloat() / (bw * bh)
            if (area >= 3 && ratio in 0.6f..1.6f && fill >= 0.55f && area > bestArea) {
                bestArea = area
                best = PointF((sx.toFloat() / area + 0.5f) * SCALE, (sy.toFloat() / area + 0.5f) * SCALE)
            }
        }
        return best
    }

    override fun onDestroy() {
        overlay?.let { wm.removeView(it) }
        reader?.close(); projection?.stop(); thread.quitSafely()
        super.onDestroy()
    }

    class AimView(c: Context) : View(c) {
        @Volatile private var pts: FloatArray? = null
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.YELLOW; strokeWidth = 5f; style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(18f, 12f), 0f)
        }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.CYAN }

        fun setPath(p: FloatArray?) { pts = p; postInvalidate() }

        override fun onDraw(c: Canvas) {
            val p = pts ?: return
            if (p.size < 4) return
            val path = Path().apply {
                moveTo(p[0], p[1])
                var i = 2; while (i < p.size) { lineTo(p[i], p[i + 1]); i += 2 }
            }
            c.drawPath(path, line)
            c.drawCircle(p[p.size - 2], p[p.size - 1], 14f, dot)
        }
    }
}
