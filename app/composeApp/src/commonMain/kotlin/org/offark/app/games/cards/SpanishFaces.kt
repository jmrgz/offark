package org.offark.app.games.cards

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate

/*
 * The drawing of the Spanish deck, in plain shapes (no images, no third-party artwork):
 * - number cards 1–7 carry that many pips in the traditional arrangements (crossed swords and clubs on 2 and 3);
 * - sota, caballo and rey are simple figures (a standing page, a rider on a horse, a crowned king) holding
 *   their suit;
 * - the frame has the traditional breaks ("pausas") that tell the suit: none oros, one copas, two espadas,
 *   three bastos.
 * Small cards (table rows, a run in cinquillo) keep the corner number and one big pip.
 */

private val GOLD_LIGHT = Color(0xFFFFE082)
private val SHADE = Color(0x55000000)
private val SKIN = Color(0xFFF3CFA8)
private val INK = Color(0xFF3E2723)
private val LEGS = Color(0xFF4E342E)
private val HORSE = Color(0xFF8D6E63)
private val OUTLINE = Color(0xAA2B1B10)
private val CROWN = Color(0xFFF9A825)
private val ERMINE = Color(0xFFF5F5F5)
private val BEARD = Color(0xFF9E9E9E)

/** Width : height of a sword or a club pip. */
private const val LONG_ASPECT = 0.34f

private fun round(suit: Int) = suit == OROS || suit == COPAS

internal fun path(pts: List<Offset>): Path = Path().apply {
    moveTo(pts[0].x, pts[0].y)
    for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
    close()
}

/** The suit shape in a box: round suits fill it, swords and clubs are tall (see [LONG_ASPECT]). */
internal fun DrawScope.suitShape(suit: Int, color: Color, l: Float, t: Float, w: Float, h: Float) {
    when (suit) {
        OROS -> {
            val r = minOf(w, h) * 0.48f
            val c = Offset(l + w / 2, t + h / 2)
            drawCircle(color, r, c)
            drawCircle(GOLD_LIGHT, r * 0.78f, c)
            drawCircle(color, r * 0.56f, c, style = Stroke(r * 0.1f))
            drawCircle(color, r * 0.2f, c)
        }
        COPAS -> {
            val bowl = Path().apply {
                moveTo(l + w * 0.12f, t + h * 0.08f)
                lineTo(l + w * 0.88f, t + h * 0.08f)
                quadraticTo(l + w * 0.9f, t + h * 0.56f, l + w * 0.5f, t + h * 0.58f)
                quadraticTo(l + w * 0.1f, t + h * 0.56f, l + w * 0.12f, t + h * 0.08f)
                close()
            }
            drawPath(bowl, color)
            drawRect(color, Offset(l + w * 0.43f, t + h * 0.55f), Size(w * 0.14f, h * 0.26f))
            drawOval(color, Offset(l + w * 0.24f, t + h * 0.76f), Size(w * 0.52f, h * 0.16f))
            drawRect(Color(0x66FFFFFF), Offset(l + w * 0.2f, t + h * 0.13f), Size(w * 0.6f, h * 0.06f))
        }
        ESPADAS -> {
            drawPath(
                path(listOf(
                    Offset(l + w * 0.5f, t), Offset(l + w * 0.68f, t + h * 0.1f), Offset(l + w * 0.64f, t + h * 0.68f),
                    Offset(l + w * 0.36f, t + h * 0.68f), Offset(l + w * 0.32f, t + h * 0.1f),
                )),
                color,
            )
            drawLine(SHADE, Offset(l + w * 0.5f, t + h * 0.08f), Offset(l + w * 0.5f, t + h * 0.64f), strokeWidth = w * 0.08f)
            drawRoundRect(color, Offset(l, t + h * 0.66f), Size(w, h * 0.06f), CornerRadius(w * 0.12f))
            drawRect(color, Offset(l + w * 0.38f, t + h * 0.72f), Size(w * 0.24f, h * 0.19f))
            drawCircle(color, w * 0.2f, Offset(l + w * 0.5f, t + h * 0.93f))
        }
        else -> {
            val club = Path().apply {
                moveTo(l + w * 0.32f, t + h)
                lineTo(l + w * 0.68f, t + h)
                lineTo(l + w * 0.92f, t + h * 0.14f)
                quadraticTo(l + w * 0.5f, t - h * 0.06f, l + w * 0.08f, t + h * 0.14f)
                close()
            }
            drawPath(club, color)
            drawCircle(SHADE, w * 0.11f, Offset(l + w * 0.36f, t + h * 0.26f))
            drawCircle(SHADE, w * 0.11f, Offset(l + w * 0.64f, t + h * 0.46f))
            drawCircle(SHADE, w * 0.09f, Offset(l + w * 0.42f, t + h * 0.68f))
            drawCircle(SHADE, w * 0.07f, Offset(l + w * 0.6f, t + h * 0.84f))
        }
    }
}

/** One pip centred at ([cx], [cy]): [size] is the diameter of a coin or cup, the height of a sword or club. */
internal fun DrawScope.pip(suit: Int, color: Color, cx: Float, cy: Float, size: Float, rot: Float = 0f) {
    val h = size
    val w = if (round(suit)) size else size * LONG_ASPECT
    if (rot == 0f) suitShape(suit, color, cx - w / 2, cy - h / 2, w, h)
    else rotate(rot, Offset(cx, cy)) { suitShape(suit, color, cx - w / 2, cy - h / 2, w, h) }
}

/** A suit symbol filling a box (a coin or a cup; a sword or a club stands upright in the middle). */
internal fun DrawScope.drawSuit(suit: Int, color: Color) {
    val s = if (round(suit)) minOf(size.width, size.height) else minOf(size.height, size.width / LONG_ASPECT)
    pip(suit, color, size.width / 2, size.height / 2, s)
}

private class Pip(val x: Float, val y: Float, val rot: Float = 0f)

/** Coins and cups: positions in the pip area (0..1) and the size as a fraction of the area width. */
private val ROUND: Map<Int, Pair<List<Pip>, Float>> = mapOf(
    1 to (listOf(Pip(0.5f, 0.5f)) to 0.78f),
    2 to (listOf(Pip(0.5f, 0.2f), Pip(0.5f, 0.8f)) to 0.44f),
    3 to (listOf(Pip(0.5f, 0.15f), Pip(0.5f, 0.5f), Pip(0.5f, 0.85f)) to 0.38f),
    4 to (listOf(Pip(0.27f, 0.2f), Pip(0.73f, 0.2f), Pip(0.27f, 0.8f), Pip(0.73f, 0.8f)) to 0.42f),
    5 to (listOf(Pip(0.27f, 0.15f), Pip(0.73f, 0.15f), Pip(0.5f, 0.5f), Pip(0.27f, 0.85f), Pip(0.73f, 0.85f)) to 0.38f),
    6 to (listOf(Pip(0.27f, 0.15f), Pip(0.73f, 0.15f), Pip(0.27f, 0.5f), Pip(0.73f, 0.5f), Pip(0.27f, 0.85f), Pip(0.73f, 0.85f)) to 0.38f),
    7 to (
        listOf(
            Pip(0.22f, 0.13f), Pip(0.78f, 0.13f), Pip(0.22f, 0.5f), Pip(0.5f, 0.5f), Pip(0.78f, 0.5f),
            Pip(0.22f, 0.87f), Pip(0.78f, 0.87f),
        ) to 0.3f
        ),
)

/** Swords and clubs: positions, rotation and the height as a fraction of the area height (2 and 3 cross). */
private val LONG: Map<Int, Pair<List<Pip>, Float>> = mapOf(
    1 to (listOf(Pip(0.5f, 0.5f)) to 0.95f),
    2 to (listOf(Pip(0.5f, 0.5f, 28f), Pip(0.5f, 0.5f, -28f)) to 0.92f),
    3 to (listOf(Pip(0.5f, 0.5f, 30f), Pip(0.5f, 0.5f, -30f), Pip(0.5f, 0.5f)) to 0.92f),
    4 to (listOf(Pip(0.3f, 0.26f), Pip(0.7f, 0.26f), Pip(0.3f, 0.74f), Pip(0.7f, 0.74f)) to 0.46f),
    5 to (listOf(Pip(0.24f, 0.26f), Pip(0.76f, 0.26f), Pip(0.5f, 0.5f), Pip(0.24f, 0.74f), Pip(0.76f, 0.74f)) to 0.46f),
    6 to (listOf(Pip(0.2f, 0.26f), Pip(0.5f, 0.26f), Pip(0.8f, 0.26f), Pip(0.2f, 0.74f), Pip(0.5f, 0.74f), Pip(0.8f, 0.74f)) to 0.46f),
    7 to (
        listOf(
            Pip(0.2f, 0.18f), Pip(0.5f, 0.18f), Pip(0.8f, 0.18f), Pip(0.5f, 0.5f),
            Pip(0.2f, 0.82f), Pip(0.5f, 0.82f), Pip(0.8f, 0.82f),
        ) to 0.33f
        ),
)

/** The frame with its breaks: oros none, copas one, espadas two, bastos three. */
private fun DrawScope.frame(suit: Int, color: Color) {
    val w = size.width
    val h = size.height
    val l = w * 0.06f
    val t = h * 0.04f
    val r = w * 0.94f
    val b = h * 0.96f
    val sw = maxOf(1f, w * 0.015f)
    val fc = color.copy(alpha = 0.6f)
    drawLine(fc, Offset(l, t), Offset(l, b), sw)
    drawLine(fc, Offset(r, t), Offset(r, b), sw)
    val gaps = suit.coerceIn(0, 3)
    val gw = w * 0.06f
    val seg = ((r - l) - gaps * gw) / (gaps + 1)
    for (y in listOf(t, b)) {
        var x = l
        repeat(gaps + 1) {
            drawLine(fc, Offset(x, y), Offset(x + seg, y), sw)
            x += seg + gw
        }
    }
}

/** Everything on a face-up card except the corner numbers. [small]: one big pip, no frame. */
internal fun DrawScope.drawSpanishFace(card: Card, small: Boolean) {
    val color = suitColor(card.s)
    val w = size.width
    val h = size.height
    if (!small) frame(card.s, color)
    if (card.figure) { drawFigure(card.s, card.r, color); return }
    if (small) {
        pip(card.s, color, w * 0.55f, h * 0.58f, if (round(card.s)) w * 0.56f else h * 0.56f)
        return
    }
    val al = w * 0.16f
    val at = h * 0.15f
    val aw = w * 0.68f
    val ah = h * 0.72f
    val (pips, f) = (if (round(card.s)) ROUND else LONG)[card.r] ?: return
    val s = if (round(card.s)) f * aw else f * ah
    for (p in pips) pip(card.s, color, al + aw * p.x, at + ah * p.y, s, p.rot)
}

private fun DrawScope.outlined(p: Path, fill: Color, sw: Float) {
    drawPath(p, fill)
    drawPath(p, OUTLINE, style = Stroke(sw))
}

/** Sota, caballo and rey. Figure box: unit u = its width, y from 0 to 1.5u, centred on the card. */
private fun DrawScope.drawFigure(suit: Int, rank: Int, color: Color) {
    val w = size.width
    val h = size.height
    val top = h * 0.1f
    val u = h * 0.8f / 1.5f
    val ox = (w - u) / 2
    fun X(x: Float) = ox + x * u
    fun Y(y: Float) = top + y * u
    fun o(x: Float, y: Float) = Offset(X(x), Y(y))
    val sw = maxOf(1f, u * 0.012f)
    val accent = if (suit != OROS) Color(0xFFD4A017) else Color(0xFF8E24AA)
    when (rank) {
        10 -> { // sota: a page standing, holding the suit
            drawRect(LEGS, o(0.38f, 0.95f), Size(0.09f * u, 0.38f * u))
            drawRect(LEGS, o(0.53f, 0.95f), Size(0.09f * u, 0.38f * u))
            drawOval(INK, o(0.32f, 1.3f), Size(0.17f * u, 0.07f * u))
            drawOval(INK, o(0.51f, 1.3f), Size(0.17f * u, 0.07f * u))
            outlined(path(listOf(o(0.33f, 0.4f), o(0.67f, 0.4f), o(0.74f, 0.98f), o(0.26f, 0.98f))), color, sw)
            drawRect(accent, o(0.3f, 0.66f), Size(0.4f * u, 0.04f * u))
            drawLine(color, o(0.64f, 0.45f), o(0.78f, 0.66f), 0.08f * u)
            drawCircle(SKIN, 0.1f * u, o(0.5f, 0.29f))
            drawOval(accent, o(0.36f, 0.16f), Size(0.28f * u, 0.07f * u))
            drawRoundRect(accent, o(0.41f, 0.1f), Size(0.18f * u, 0.09f * u), CornerRadius(0.04f * u))
            drawLine(INK, o(0.58f, 0.12f), o(0.7f, 0.02f), 0.03f * u)
            held(suit, color, X(0.8f), Y(0.6f), u)
        }
        11 -> { // caballo: a rider on a horse
            for (x in listOf(0.17f, 0.29f, 0.6f, 0.72f)) {
                drawRect(HORSE, o(x, 1.0f), Size(0.07f * u, 0.42f * u))
                drawRect(INK, o(x, 1.38f), Size(0.07f * u, 0.05f * u))
            }
            drawPath(path(listOf(o(0.12f, 0.86f), o(0f, 1.15f), o(0.08f, 1.16f))), INK)
            drawOval(HORSE, o(0.1f, 0.8f), Size(0.72f * u, 0.3f * u))
            drawPath(path(listOf(o(0.64f, 0.88f), o(0.8f, 0.84f), o(0.95f, 0.6f), o(0.84f, 0.52f))), HORSE)
            drawPath(path(listOf(o(0.82f, 0.5f), o(1f, 0.62f), o(0.97f, 0.71f), o(0.84f, 0.66f))), HORSE)
            drawPath(path(listOf(o(0.76f, 0.55f), o(0.86f, 0.5f), o(0.66f, 0.82f))), INK)
            drawCircle(INK, 0.015f * u, o(0.9f, 0.58f))
            drawRect(accent, o(0.34f, 0.82f), Size(0.26f * u, 0.16f * u))
            drawRect(LEGS, o(0.42f, 0.8f), Size(0.08f * u, 0.26f * u))
            outlined(path(listOf(o(0.36f, 0.46f), o(0.58f, 0.46f), o(0.6f, 0.84f), o(0.34f, 0.84f))), color, sw)
            drawCircle(SKIN, 0.09f * u, o(0.47f, 0.36f))
            drawRoundRect(accent, o(0.38f, 0.22f), Size(0.18f * u, 0.08f * u), CornerRadius(0.04f * u))
            drawLine(color, o(0.56f, 0.52f), o(0.72f, 0.36f), 0.07f * u)
            pip(suit, color, X(0.76f), Y(0.3f), if (round(suit)) 0.3f * u else 0.5f * u)
        }
        else -> { // rey: a crowned king in a robe
            outlined(path(listOf(o(0.32f, 0.42f), o(0.68f, 0.42f), o(0.84f, 1.38f), o(0.16f, 1.38f))), color, sw)
            drawRect(accent, o(0.47f, 0.5f), Size(0.06f * u, 0.86f * u))
            drawRoundRect(ERMINE, o(0.28f, 0.4f), Size(0.44f * u, 0.08f * u), CornerRadius(0.04f * u))
            for (x in listOf(0.36f, 0.5f, 0.64f)) drawCircle(INK, 0.012f * u, o(x, 0.44f))
            drawCircle(SKIN, 0.1f * u, o(0.5f, 0.28f))
            val beard = Path().apply {
                moveTo(X(0.4f), Y(0.3f))
                quadraticTo(X(0.5f), Y(0.5f), X(0.6f), Y(0.3f))
                close()
            }
            drawPath(beard, BEARD)
            outlined(
                path(listOf(o(0.37f, 0.2f), o(0.35f, 0.07f), o(0.43f, 0.13f), o(0.5f, 0.03f), o(0.57f, 0.13f), o(0.65f, 0.07f), o(0.63f, 0.2f))),
                CROWN, sw,
            )
            drawLine(color, o(0.64f, 0.56f), o(0.76f, 0.78f), 0.08f * u)
            held(suit, color, X(0.8f), Y(0.74f), u)
        }
    }
}

private fun DrawScope.held(suit: Int, color: Color, x: Float, y: Float, u: Float) {
    if (round(suit)) pip(suit, color, x, y, 0.3f * u) else pip(suit, color, x, y - 0.2f * u, 0.7f * u)
}
