package com.jp.haxmacro

import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.hypot

class Blob(val cx: Float, val cy: Float, val area: Int)

class Cmd(val dx: Float, val dy: Float, val kick: Boolean)

/** Acha a bola e o seu jogador na imagem (já reduzida) por cor + formato. */
class Detector(private val w: Int, private val h: Int) {
    private val mask = ByteArray(w * h)
    private val stack = IntArray(w * h)

    var ball: List<Blob> = emptyList()
        private set
    var team: List<Blob> = emptyList()
        private set

    fun run(buf: ByteBuffer, rowStride: Int, blueTeam: Boolean, yellowBall: Boolean) {
        java.util.Arrays.fill(mask, 0.toByte())
        val x0 = (w * Config.ROI_X0).toInt()
        val x1 = (w * Config.ROI_X1).toInt()
        val y0 = (h * Config.ROI_Y0).toInt()
        val y1 = (h * Config.ROI_Y1).toInt()
        for (y in y0 until y1) {
            var o = y * rowStride + x0 * 4
            var i = y * w + x0
            for (x in x0 until x1) {
                val r = buf.get(o).toInt() and 255
                val g = buf.get(o + 1).toInt() and 255
                val b = buf.get(o + 2).toInt() and 255
                var m = 0
                if (yellowBall) {
                    if (r >= 220 && g >= 160 && b <= 110 && r - b >= 120) m = 1
                } else if (r >= 235 && g >= 235 && b >= 235) {
                    m = 1
                }
                if (m == 0) {
                    m = if (blueTeam) {
                        if (b >= 190 && r <= 130 && g in 100..190 && b - r >= 90) 2 else 0
                    } else {
                        if (r >= 190 && g in 60..160 && b <= 140 && r - g >= 60 && r - b >= 70) 2 else 0
                    }
                }
                mask[i] = m.toByte()
                o += 4
                i++
            }
        }
        ball = blobs(1, 25, 600)
        team = blobs(2, 70, 1500)
    }

    private fun blobs(cls: Int, minA: Int, maxA: Int): List<Blob> {
        val c = cls.toByte()
        val out = ArrayList<Blob>()
        for (start in mask.indices) {
            if (mask[start] != c) continue
            var sp = 0
            stack[sp++] = start
            mask[start] = 0
            var area = 0
            var sx = 0L
            var sy = 0L
            var minX = w
            var maxX = 0
            var minY = h
            var maxY = 0
            while (sp > 0) {
                val p = stack[--sp]
                val px = p % w
                val py = p / w
                area++
                sx += px
                sy += py
                if (px < minX) minX = px
                if (px > maxX) maxX = px
                if (py < minY) minY = py
                if (py > maxY) maxY = py
                if (px > 0 && mask[p - 1] == c) { mask[p - 1] = 0; stack[sp++] = p - 1 }
                if (px < w - 1 && mask[p + 1] == c) { mask[p + 1] = 0; stack[sp++] = p + 1 }
                if (py > 0 && mask[p - w] == c) { mask[p - w] = 0; stack[sp++] = p - w }
                if (py < h - 1 && mask[p + w] == c) { mask[p + w] = 0; stack[sp++] = p + w }
            }
            if (area < minA || area > maxA) continue
            val bw = maxX - minX + 1
            val bh = maxY - minY + 1
            val aspect = bw.toFloat() / bh
            val fill = area.toFloat() / (bw * bh)
            if (aspect in 0.65f..1.55f && fill >= 0.55f) {
                out.add(Blob(sx.toFloat() / area, sy.toFloat() / area, area))
            }
        }
        return out
    }
}

/** Estratégia: ir pra trás da bola (alinhado com o gol) e empurrar/chutar pra frente. */
object Brain {
    fun decide(p: Blob, b: Blob, rp: Float, rb: Float, dir: Int): Cmd {
        val contact = rp + rb
        val ax = dir * (b.cx - p.cx)   // > 0: a bola está à frente do jogador, na direção do ataque
        val ay = p.cy - b.cy
        val dist = hypot(b.cx - p.cx, b.cy - p.cy)
        val offset = contact + rp * 1.2f

        val tx: Float
        val ty: Float
        if (ax > 0f && abs(ay) < rp * 1.4f) {
            // alinhado atrás da bola: empurra
            tx = b.cx; ty = b.cy
        } else if (ax > 0f) {
            // atrás da bola, mas fora de linha: ajusta
            tx = b.cx - dir * offset; ty = b.cy
        } else {
            // à frente da bola: dá a volta por fora
            val side = if (ay >= 0f) 1f else -1f
            tx = b.cx - dir * offset * 1.6f
            ty = b.cy + side * (contact + rp * 2.4f)
        }

        val kick = ax > dist * 0.35f && dist < contact * 1.3f + 3f
        var dx = tx - p.cx
        var dy = ty - p.cy
        val n = hypot(dx, dy)
        if (n < 2f) { dx = 0f; dy = 0f } else { dx /= n; dy /= n }
        return Cmd(dx, dy, kick)
    }
}
