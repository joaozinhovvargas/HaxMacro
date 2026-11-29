package com.jp.haxmacro

import kotlin.math.abs
import kotlin.math.hypot

class Brain(private val dir: Int) {
    private var circling = false
    private var side = 1f
    private var pdx = 0f
    private var pdy = 0f

    fun decide(
        px: Float, py: Float,
        bx: Float, by: Float,
        aimX: Float, aimY: Float,
        rp: Float, rb: Float
    ): Cmd {
        val contact = rp + rb
        val dist = hypot(bx - px, by - py)
        val ax = dir * (aimX - px)
        val adist = hypot(aimX - px, aimY - py).coerceAtLeast(0.001f)

        if (circling) {
            if (ax > contact * 0.6f || adist > contact * 5f) circling = false
        } else {
            if (ax < contact * 0.1f && adist < contact * 4.5f) circling = true
        }

        val vx: Float
        val vy: Float
        if (circling) {
            val nx = (px - aimX) / adist
            val ny = (py - aimY) / adist
            if (abs(ny) > 0.25f) side = if (ny * dir > 0f) 1f else -1f
            val tx = -ny * side
            val ty = nx * side
            val ringR = contact * 2.3f
            val radial = ((ringR - adist) / ringR * 1.6f).coerceIn(-0.8f, 1f)
            vx = tx + nx * radial
            vy = ty + ny * radial
        } else {
            val behindX = aimX - dir * (contact + rp * 0.5f)
            val lateral = abs(py - aimY)
            val k = (1f - lateral / (contact * 2.5f)).coerceIn(0f, 1f)
            val tx = behindX + (aimX - behindX) * k
            vx = tx - px
            vy = aimY - py
        }

        val kick = dir * (bx - px) > contact * 0.15f && dist < contact * 1.4f + 3f

        val n = hypot(vx, vy)
        var dx = 0f
        var dy = 0f
        if (n > 0.001f) { dx = vx / n; dy = vy / n }
        dx = pdx * 0.3f + dx * 0.7f
        dy = pdy * 0.3f + dy * 0.7f
        pdx = dx
        pdy = dy
        val m = hypot(dx, dy)
        if (m > 0.001f) { dx /= m; dy /= m } else { dx = 0f; dy = 0f }
        return Cmd(dx, dy, kick)
    }
}
