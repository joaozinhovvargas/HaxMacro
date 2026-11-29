package com.jp.haxmacro

import android.content.Context

object Config {
    // Área do campo na tela (frações da tela). Valores para o Hax Boost com o chat aberto.
    // Se o seu layout for diferente (chat escondido, outro celular), ajuste aqui.
    const val ROI_X0 = 0.23f
    const val ROI_Y0 = 0.09f
    const val ROI_X1 = 0.81f
    const val ROI_Y1 = 0.585f

    // Joystick e botão CHUTAR do Hax Boost (centro em fração da tela; raio em fração da largura)
    const val JOY_CX = 0.15f
    const val JOY_CY = 0.764f
    const val JOY_R = 0.062f
    const val KICK_CX = 0.905f
    const val KICK_CY = 0.764f

    fun prefs(c: Context) = c.getSharedPreferences("haxmacro", Context.MODE_PRIVATE)
    fun blueTeam(c: Context) = prefs(c).getBoolean("blue", false)
    fun attackRight(c: Context) = !prefs(c).getBoolean("left", false)
    fun yellowBall(c: Context) = prefs(c).getBoolean("yellow", false)
}
