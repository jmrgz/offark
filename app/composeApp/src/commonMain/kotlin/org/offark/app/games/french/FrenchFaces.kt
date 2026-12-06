package org.offark.app.games.french

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

/*
 * The middle of a French card, in plain shapes: 2–10 with their pips in the standard layout, the ace with one
 * big pip, and jack, queen and king as simple drawn busts (cap and feather; small crown and long hair; crown
 * and beard) wearing the suit. The corner (rank and suit) is drawn by FrenchCardFace.
 */

private val SKIN = Color(0xFFF3CFA8)
private val INK = Color(0xFF3E2723)
private val GOLD = Color(0xFFF9A825)
private val HAIR = Color(0xFF6D4C41)
private val BEARD = Color(0xFF8D6E63)
private val OUTLINE = Color(0xAA2B1B10)

private const val L = 0.18f
private const val C = 0.5f
private const val R = 0.82f

/** Pip centres in the pip area (0..1), for 2..10. */
private val LAYOUT: Map<Int, List<Pair<Float, Float>>> = mapOf(
    2 to listOf(C to 0.08f, C to 0.92f),
    3 to listOf(C to 0.08f, C to 0.5f, C to 0.92f),
    4 to listOf(L to 0.08f, R to 0.08f, L to 0.92f, R to 0.92f),
    5 to listOf(L to 0.08f, R to 0.08f, C to 0.5f, L to 0.92f, R to 0.92f),
    6 to listOf(L to 0.08f, R to 0.08f, L to 0.5f, R to 0.5f, L to 0.92f, R to 0.92f),
    7 to listOf(L to 0.08f, R to 0.08f, C to 0.29f, L to 0.5f, R to 0.5f, L to 0.92f, R to 0.92f),
    8 to listOf(L to 0.08f, R to 0.08f, C to 0.29f, L to 0.5f, R to 0.5f, C to 0.71f, L to 0.92f, R to 0.92f),
    9 to listOf(L to 0.08f, R to 0.08f, L to 0.36f, R to 0.36f, C to 0.5f, L to 0.64f, R to 0.64f, L to 0.92f, R to 0.92f),
    10 to listOf(
        L to 0.08f, R to 0.08f, C to 0.22f, L to 0.36f, R to 0.36f,
        L to 0.64f, R to 0.64f, C to 0.78f, L to 0.92f, R to 0.92f,
    ),
)

/** [full]: the card is big enough and not covered: every pip, or the figure. Otherwise one big pip. */
internal fun DrawScope.drawFrenchFace(card: FCard, full: Boolean) {
    val color = frenchSuitColor(card.s)
    val w = size.width
    val h = size.height
    if (full && card.r >= 11) { drawBust(card.s, card.r, color); return }
    if (!full || card.r == 1 || card.r >= 11) {
        val s = w * (if (card.r == 1 && full) 0.56f else 0.5f)
        frenchSuitIn(card.s, color, (w - s) / 2, h * 0.58f - s / 2, s, s)
        return
    }
    val al = w * 0.12f
    val at = h * 0.27f
    val aw = w * 0.76f
    val ah = h * 0.66f
    val s = minOf(aw * 0.34f, ah * 0.2f)
    for ((x, y) in LAYOUT[card.r] ?: return) frenchSuitIn(card.s, color, al + aw * x - s / 2, at + ah * y - s / 2, s, s)
}

private fun poly(pts: List<Offset>) = Path().apply {
    moveTo(pts[0].x, pts[0].y)
    for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
    close()
}

private fun DrawScope.outlined(p: Path, fill: Color, sw: Float) {
    drawPath(p, fill)
    drawPath(p, OUTLINE, style = Stroke(sw))
}

/** Jack, queen or king: a bust in a tinted box; unit u = box width, y from 0 to 1.2u. */
private fun DrawScope.drawBust(suit: Int, rank: Int, color: Color) {
    val w = size.width
    val h = size.height
    val bl = w * 0.14f
    val bt = h * 0.26f
    val bw = w * 0.72f
    val bh = h * 0.68f
    val u = minOf(bw, bh / 1.2f)
    val ox = bl + (bw - u) / 2
    val oy = bt + (bh - 1.2f * u) / 2
    fun X(x: Float) = ox + x * u
    fun Y(y: Float) = oy + y * u
    fun o(x: Float, y: Float) = Offset(X(x), Y(y))
    val sw = maxOf(1f, u * 0.015f)
    drawRoundRect(color.copy(alpha = 0.1f), o(0f, 0f), Size(u, 1.2f * u), CornerRadius(u * 0.06f))
    val robe = Path().apply {
        moveTo(X(0.08f), Y(1.2f))
        quadraticTo(X(0.1f), Y(0.72f), X(0.5f), Y(0.7f))
        quadraticTo(X(0.9f), Y(0.72f), X(0.92f), Y(1.2f))
        close()
    }
    outlined(robe, color, sw)
    drawRect(GOLD, o(0.46f, 0.72f), Size(0.08f * u, 0.48f * u))
    if (rank == 12) drawOval(HAIR, o(0.24f, 0.28f), Size(0.52f * u, 0.6f * u))
    drawCircle(SKIN, 0.19f * u, o(0.5f, 0.5f))
    drawCircle(INK, 0.022f * u, o(0.43f, 0.48f))
    drawCircle(INK, 0.022f * u, o(0.57f, 0.48f))
    when (rank) {
        13 -> {
            val beard = Path().apply {
                moveTo(X(0.33f), Y(0.54f))
                quadraticTo(X(0.5f), Y(0.86f), X(0.67f), Y(0.54f))
                lineTo(X(0.6f), Y(0.6f))
                quadraticTo(X(0.5f), Y(0.66f), X(0.4f), Y(0.6f))
                close()
            }
            drawPath(beard, BEARD)
            outlined(poly(listOf(o(0.3f, 0.36f), o(0.27f, 0.12f), o(0.39f, 0.22f), o(0.5f, 0.06f), o(0.61f, 0.22f), o(0.73f, 0.12f), o(0.7f, 0.36f))), GOLD, sw)
        }
        12 -> outlined(poly(listOf(o(0.34f, 0.36f), o(0.34f, 0.22f), o(0.42f, 0.28f), o(0.5f, 0.18f), o(0.58f, 0.28f), o(0.66f, 0.22f), o(0.66f, 0.36f))), GOLD, sw)
        else -> {
            val cap = Path().apply {
                moveTo(X(0.28f), Y(0.4f))
                quadraticTo(X(0.3f), Y(0.18f), X(0.5f), Y(0.2f))
                quadraticTo(X(0.72f), Y(0.2f), X(0.74f), Y(0.4f))
                close()
            }
            outlined(cap, color, sw)
            drawLine(GOLD, o(0.66f, 0.26f), o(0.86f, 0.06f), 0.05f * u)
        }
    }
    val s = 0.26f * u
    frenchSuitIn(suit, Color.White, X(0.5f) - s / 2, Y(0.92f) - s / 2, s, s)
}
