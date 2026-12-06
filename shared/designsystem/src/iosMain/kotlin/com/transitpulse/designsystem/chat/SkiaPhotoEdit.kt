package com.transitpulse.designsystem.chat

import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface

/** 用 Skia 旋转 / 裁切照片并编码为 JPEG（桌面与 iOS 共用同一实现）。 */
internal fun skiaEditPhoto(bytes: ByteArray, quarterTurns: Int, squareCrop: Boolean): ByteArray? = runCatching {
    val src = Image.makeFromEncoded(bytes)
    val turns = ((quarterTurns % 4) + 4) % 4
    val (cx, cy, cs) = if (squareCrop) PhotoEditMath.squareRect(src.width, src.height) else Triple(0, 0, 0)
    val cw = if (squareCrop) cs else src.width
    val ch = if (squareCrop) cs else src.height
    val outW = if (turns % 2 == 1) ch else cw
    val outH = if (turns % 2 == 1) cw else ch
    val surface = Surface.makeRasterN32Premul(outW, outH)
    val canvas = surface.canvas
    canvas.translate(outW / 2f, outH / 2f)
    canvas.rotate(90f * turns)
    canvas.translate(-cw / 2f, -ch / 2f)
    canvas.drawImageRect(src, Rect.makeXYWH(cx.toFloat(), cy.toFloat(), cw.toFloat(), ch.toFloat()),
        Rect.makeWH(cw.toFloat(), ch.toFloat()))
    surface.makeImageSnapshot().encodeToData(EncodedImageFormat.JPEG, 90)?.bytes
}.getOrNull()

/** 头像：居中正方形裁切 + 缩放到 [side]，JPEG 85。 */
internal fun skiaAvatarJpeg(bytes: ByteArray, side: Int): ByteArray? = runCatching {
    val src = Image.makeFromEncoded(bytes)
    val (cx, cy, cs) = PhotoEditMath.squareRect(src.width, src.height)
    val out = minOf(side, cs)
    val surface = Surface.makeRasterN32Premul(out, out)
    surface.canvas.drawImageRect(src, Rect.makeXYWH(cx.toFloat(), cy.toFloat(), cs.toFloat(), cs.toFloat()),
        Rect.makeWH(out.toFloat(), out.toFloat()), org.jetbrains.skia.SamplingMode.LINEAR, null, true)
    surface.makeImageSnapshot().encodeToData(EncodedImageFormat.JPEG, 85)?.bytes
}.getOrNull()
