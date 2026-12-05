package com.transitpulse.designsystem.chat

/** 平台图像编辑的公共部分：计算裁切区域。 */
internal object PhotoEditMath {
    /** 居中正方形裁切：返回 (x, y, size)。 */
    fun squareRect(w: Int, h: Int): Triple<Int, Int, Int> {
        val s = minOf(w, h)
        return Triple((w - s) / 2, (h - s) / 2, s)
    }
}
