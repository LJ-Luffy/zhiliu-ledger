package dev.shisui.ledger

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.min
import kotlin.random.Random

internal val Folio.lake get() = this == Folio.TIDE || this == Folio.CLOUD

/**
 * The same folded boat as the launcher, on a 360-unit drawing surface. Paths and
 * shaders live for the lifetime of the measured cover. The sky ends in a solid
 * colour so large text can extend the bottom without stretching the illustration.
 */
internal fun Modifier.lake(
    folio: Folio,
    quiet: Boolean = false,
    miniature: Boolean = false,
    drift: () -> Float = { 0f }
) = drawWithCache {
    val night = folio.dark
    fun hue(dark: Int, light: Int) = rgb(if (night) dark else light)
    val scale = min(size.width / 360f, size.height / 161f)
    val width = 360f * scale
    val height = 206f * scale
    val ground = rgb(folio.cover)
    val sky = Brush.linearGradient(
        0f to hue(0x2f4671, 0xf2f9ff),
        .42f to hue(0x203352, 0xe5f0ff),
        1f to hue(0x172b51, 0xcddff9),
        end = Offset(size.width, height * .62f)
    )
    val dawn = Brush.radialGradient(
        0f to hue(0x94c9ff, 0xfff5dd),
        .31f to hue(0x608bd9, 0xe1edff),
        .62f to hue(0x3a5d9c, 0xb7d5fd).copy(alpha = .78f),
        1f to ground.copy(alpha = 0f),
        center = Offset(303f, 99f), radius = 154f
    )
    val haze = Brush.radialGradient(
        listOf(hue(0xffe6cb, 0xfff1bf), hue(0xffd8ac, 0xfffff9).copy(alpha = 0f)),
        Offset(308f, 48f), 44f
    )
    val sun = Brush.verticalGradient(
        listOf(hue(0xfff9ed, 0xffedc1), hue(0xffddb9, 0xffc183)), 33f, 62f
    )
    val glow = Brush.horizontalGradient(
        0f to ground.copy(alpha = 0f),
        .61f to hue(0x8fc3ff, 0xffffff).copy(alpha = .54f),
        1f to ground.copy(alpha = 0f), startX = 173f, endX = 371f
    )
    val distant = Path().apply {
        moveTo(148f, 111f)
        cubicTo(185f, 107f, 226f, 71f, 263f, 79f)
        cubicTo(291f, 86f, 326f, 88f, 369f, 47f)
        lineTo(369f, 115f); lineTo(148f, 115f); close()
    }
    val near = Path().apply {
        moveTo(127f, 105f)
        cubicTo(186f, 65f, 227f, 75f, 262f, 93f)
        cubicTo(285f, 104f, 321f, 74f, 372f, 71f)
        lineTo(372f, 123f); lineTo(127f, 123f); close()
    }
    val shore = Path().apply {
        moveTo(108f, 127f)
        cubicTo(186f, 117f, 190f, 82f, 237f, 92f)
        cubicTo(297f, 105f, 315f, 110f, 369f, 87f)
        lineTo(369f, 164f); lineTo(108f, 164f); close()
    }
    val water = Brush.verticalGradient(
        0f to hue(0x89b9f0, 0xe5f7fe),
        .12f to hue(0x658cd1, 0xbfddfd),
        .49f to hue(0x365693, 0xb5cef4),
        1f to ground, startY = 102f, endY = 158f
    )
    val mist = Brush.horizontalGradient(
        0f to ground, .38f to ground.copy(alpha = .95f),
        .57f to ground.copy(alpha = .75f), .74f to ground.copy(alpha = .05f),
        1f to ground.copy(alpha = 0f), startX = size.width - width, endX = size.width
    )
    val lowMist = Brush.verticalGradient(
        0f to ground.copy(alpha = 0f), .38f to ground.copy(alpha = .13f),
        .77f to ground.copy(alpha = .92f), 1f to ground,
        startY = scale * 111f, endY = scale * 162f
    )
    val reflection = Brush.radialGradient(
        listOf(Color.White.copy(alpha = .59f), Color.White.copy(alpha = 0f)),
        Offset(290f, 109f), 42f
    )
    // Fold facets share their edges. Slightly overlapping the underside prevents
    // antialiasing from punching pinholes where two shades of paper meet.
    fun fold(vararg coords: Float): Path = Path().apply {
        moveTo(coords[0], coords[1])
        for (i in 2 until coords.size step 2) lineTo(coords[i], coords[i + 1])
        close()
    }
    val keel = fold(255f, 87f, 287f, 93f, 323f, 79f, 308f, 106f, 269f, 108f)
    val stern = fold(255f, 87f, 288f, 94f, 269f, 108f)
    val back = fold(255f, 87f, 290f, 90f, 323f, 79f, 290f, 101f)
    val tail = fold(268f, 94f, 287f, 71f, 303f, 90f, 285f, 101f)
    val shadow = fold(287f, 71f, 303f, 90f, 291f, 97f)
    val prow = fold(269f, 108f, 323f, 79f, 308f, 106f)
    val paper = Brush.linearGradient(
        listOf(hue(0xf1f6ff, 0x648ddb), hue(0xb5d6ff, 0x315fb0)),
        Offset(256f, 85f), Offset(281f, 105f)
    )
    val front = Brush.linearGradient(
        listOf(hue(0xfff5e0, 0x83b0ff), hue(0xfffdfb, 0x3766bb), hue(0xb9d3ff, 0x24457c)),
        Offset(319f, 81f), Offset(303f, 116f)
    )
    val stars = Random(27).run {
        if (miniature || !night) emptyList()
        else List(32) { Offset(182f + nextFloat() * 176f, 3f + nextFloat() * 71f) }
    }
    val ripples = Random(42).run {
        List(if (miniature) 14 else 57) {
            val depth = nextFloat()
            val y = 109f + 30f * depth
            val dx = (nextFloat() - .5f) * (119f - 72f * depth)
            val length = 1.2f + (9f - 4f * depth) * nextFloat()
            Offset(289f + dx, y) to Offset(289f + dx + length, y - .19f)
        }
    }
    val ridge = if (night) Color.White else rgb(0x608ccd)
    val waterLine = Stroke(width = .45f)
    val boatShadow = Brush.horizontalGradient(
        listOf(ground.copy(alpha = 0f), hue(0x0e2a5f, 0x6096cb), ground.copy(alpha = 0f)),
        startX = 250f, endX = 332f
    )
    onDrawBehind {
        drawRect(sky)
        withTransform({
            translate(size.width - width, 0f)
            scale(scale, scale, Offset.Zero)
        }) {
            drawCircle(dawn, 154f, Offset(303f, 99f))
            stars.forEachIndexed { i, point ->
                drawCircle(Color.White, if (i % 6 == 0) .83f else .50f, point,
                    alpha = if (i % 4 == 0) .81f else .42f)
            }
            drawCircle(haze, 44f, Offset(308f, 48f), alpha = if (night) .31f else .8f)
            drawCircle(sun, 12.5f, Offset(308f, 48f))
            drawPath(distant, hue(0x5275b4, 0xb7d4fa), .67f)
            drawPath(distant, ridge, .29f, style = waterLine)
            drawPath(near, hue(0x33568e, 0x97bcec), .73f)
            drawPath(near, ridge, .35f, style = waterLine)
            drawPath(shore, hue(0x1c3d73, 0x769fda), .70f)
            drawPath(shore, ridge, .6f, style = waterLine)
            drawRect(water, Offset(0f, 102f), androidx.compose.ui.geometry.Size(363f, 64f))
            drawLine(glow, Offset(173f, 102f), Offset(371f, 102f), 1.1f)
            drawCircle(reflection, 42f, Offset(290f, 109f), alpha = .44f)
            ripples.forEachIndexed { i, (a, b) ->
                drawLine(Color.White, a, b, .57f, StrokeCap.Round, alpha = if (i % 4 == 0) .73f else .38f)
            }
            withTransform({ translate(drift().coerceIn(-1f, 1f) * 9f, 0f) }) {
                drawLine(boatShadow, Offset(250f, 108f), Offset(332f, 107f), 2.2f, alpha = .73f)
                drawPath(keel, hue(0x87aae9, 0x4773c3))
                drawPath(back, hue(0x7393d7, 0x345891))
                drawPath(tail, hue(0xe4efff, 0xffffff))
                drawPath(shadow, hue(0x9dbafa, 0xafcaff))
                drawPath(stern, paper)
                drawPath(prow, front)
                drawLine(Color.White, Offset(270f, 107.5f), Offset(323f, 79f), .56f, alpha = .9f)
            }
        }
        drawRect(mist)
        drawRect(lowMist)
        if (quiet) drawRect(ground, alpha = .77f)
    }
}
