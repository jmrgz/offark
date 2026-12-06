package org.offark.app.games.ajedrez

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

/**
 * Chess pieces drawn as shapes, not as text: the Unicode chess glyphs depend on the phone's fonts (some show
 * the pawn as a colour emoji, others nothing at all), so the board draws its own. White pieces are light with
 * a dark outline, black ones dark with a light outline: both read on light and dark squares and in dark mode.
 */
object ChessPieces {
    val WHITE_FILL = Color(0xFFFAF8F2)
    val WHITE_LINE = Color(0xFF1E1E1E)
    val BLACK_FILL = Color(0xFF1E1E1E)
    val BLACK_LINE = Color(0xFFEDEDED)

    /** [c]: 'P', 'N', 'B', 'R', 'Q', 'K' (white) or lower case (black). */
    @Composable
    fun Piece(c: Char, modifier: Modifier) {
        Canvas(modifier) { drawPiece(c) }
    }

    fun DrawScope.drawPiece(c: Char) {
        val white = c.isUpperCase()
        val side = size.minDimension
        val left = (size.width - side) / 2
        val top = (size.height - side) / 2
        val path = shape(c.lowercaseChar(), side, left, top)
        drawPath(path, if (white) WHITE_FILL else BLACK_FILL)
        drawPath(path, if (white) WHITE_LINE else BLACK_LINE, style = Stroke(width = side * 0.045f, join = StrokeJoin.Round))
        // Inner details in the outline colour.
        val line = if (white) WHITE_LINE else BLACK_LINE
        fun p(x: Float, y: Float) = Offset(left + x * side, top + y * side)
        when (c.lowercaseChar()) {
            'b' -> drawLine(line, p(0.46f, 0.36f), p(0.56f, 0.46f), strokeWidth = side * 0.04f)
            'n' -> drawCircle(line, side * 0.035f, p(0.48f, 0.3f))
            else -> {}
        }
    }

    private fun shape(t: Char, side: Float, left: Float, top: Float): Path {
        fun x(v: Float) = left + v * side
        fun y(v: Float) = top + v * side
        fun rect(l: Float, t0: Float, r: Float, b: Float) = Path().apply { addRect(Rect(x(l), y(t0), x(r), y(b))) }
        fun oval(l: Float, t0: Float, r: Float, b: Float) = Path().apply { addOval(Rect(x(l), y(t0), x(r), y(b))) }
        fun poly(vararg pts: Float) = Path().apply {
            moveTo(x(pts[0]), y(pts[1]))
            var i = 2
            while (i < pts.size) { lineTo(x(pts[i]), y(pts[i + 1])); i += 2 }
            close()
        }
        fun union(vararg ps: Path): Path = ps.reduce { a, b -> Path().apply { op(a, b, PathOperation.Union) } }
        val base = rect(0.2f, 0.8f, 0.8f, 0.9f)
        return when (t) {
            'p' -> union(
                base,
                poly(0.4f, 0.46f, 0.6f, 0.46f, 0.7f, 0.8f, 0.3f, 0.8f),
                oval(0.37f, 0.2f, 0.63f, 0.46f),
            )
            'r' -> union(
                base,
                rect(0.3f, 0.36f, 0.7f, 0.8f),
                poly(
                    0.24f, 0.36f, 0.24f, 0.14f, 0.34f, 0.14f, 0.34f, 0.22f, 0.45f, 0.22f, 0.45f, 0.14f,
                    0.55f, 0.14f, 0.55f, 0.22f, 0.66f, 0.22f, 0.66f, 0.14f, 0.76f, 0.14f, 0.76f, 0.36f,
                ),
            )
            'n' -> union(
                base,
                poly(
                    0.3f, 0.8f, 0.74f, 0.8f, 0.72f, 0.52f, 0.7f, 0.3f, 0.6f, 0.17f, 0.5f, 0.13f, 0.46f, 0.07f,
                    0.41f, 0.15f, 0.3f, 0.24f, 0.2f, 0.44f, 0.22f, 0.53f, 0.3f, 0.55f, 0.42f, 0.46f, 0.46f, 0.52f, 0.32f, 0.66f,
                ),
            )
            'b' -> union(
                base,
                rect(0.33f, 0.7f, 0.67f, 0.8f),
                oval(0.32f, 0.2f, 0.68f, 0.72f),
                oval(0.44f, 0.08f, 0.56f, 0.2f),
            )
            'q' -> union(
                base,
                poly(0.26f, 0.8f, 0.15f, 0.3f, 0.35f, 0.56f, 0.38f, 0.2f, 0.5f, 0.52f, 0.62f, 0.2f, 0.65f, 0.56f, 0.85f, 0.3f, 0.74f, 0.8f),
                oval(0.1f, 0.22f, 0.2f, 0.32f), oval(0.33f, 0.12f, 0.43f, 0.22f), oval(0.45f, 0.08f, 0.55f, 0.18f),
                oval(0.57f, 0.12f, 0.67f, 0.22f), oval(0.8f, 0.22f, 0.9f, 0.32f),
            )
            else -> union( // king
                base,
                poly(0.26f, 0.8f, 0.18f, 0.42f, 0.36f, 0.34f, 0.5f, 0.4f, 0.64f, 0.34f, 0.82f, 0.42f, 0.74f, 0.8f),
                rect(0.45f, 0.06f, 0.55f, 0.38f),
                rect(0.36f, 0.13f, 0.64f, 0.22f),
            )
        }
    }
}
