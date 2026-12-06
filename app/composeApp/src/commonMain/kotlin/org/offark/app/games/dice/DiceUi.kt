package org.offark.app.games.dice

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Dice and domino halves drawn with shapes (no images), shared by Dominó, Cinco dados, La oca and Parchís.
 */

/** Where the pips of [n] (0–6) go, in a unit square. */
fun pipSpots(n: Int): List<Pair<Float, Float>> {
    val l = 0.25f; val c = 0.5f; val r = 0.75f
    return when (n) {
        1 -> listOf(c to c)
        2 -> listOf(l to l, r to r)
        3 -> listOf(l to l, c to c, r to r)
        4 -> listOf(l to l, r to l, l to r, r to r)
        5 -> listOf(l to l, r to l, c to c, l to r, r to r)
        6 -> listOf(l to l, r to l, l to c, r to c, l to r, r to r)
        else -> emptyList()
    }
}

/** The pips of [n] inside the square at [topLeft] of side [side]. */
fun DrawScope.drawPips(n: Int, topLeft: Offset, side: Float, color: Color) {
    val radius = side * 0.09f
    for ((x, y) in pipSpots(n)) drawCircle(color, radius, Offset(topLeft.x + x * side, topLeft.y + y * side))
}

/** One die. [value] 0 = not rolled yet (blank face). [held]: drawn highlighted (kept between rolls). */
@Composable
fun DieFace(value: Int, size: Dp = 48.dp, held: Boolean = false, onClick: (() -> Unit)? = null, label: String = "$value") {
    val cs = MaterialTheme.colorScheme
    val face = if (held) cs.primaryContainer else cs.surfaceContainerHighest
    val pip = if (held) cs.onPrimaryContainer else cs.onSurface
    val edge = if (held) cs.primary else cs.outline
    val shape = RoundedCornerShape(size * 0.18f)
    var m = Modifier.size(size).clip(shape).border(if (held) 3.dp else 1.dp, edge, shape)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Canvas(m.semantics { contentDescription = label }) {
        drawRoundRect(face, cornerRadius = CornerRadius(this.size.minDimension * 0.18f))
        drawPips(value, Offset.Zero, this.size.minDimension, pip)
    }
}

/** A domino half-face outline helper: a rounded tile of [w] x [h] at [topLeft]. */
fun DrawScope.drawTileBody(topLeft: Offset, w: Float, h: Float, fill: Color, edge: Color) {
    val cr = CornerRadius(minOf(w, h) * 0.15f)
    drawRoundRect(fill, topLeft, Size(w, h), cr)
    drawRoundRect(edge, topLeft, Size(w, h), cr, style = Stroke(width = minOf(w, h) * 0.05f))
}
