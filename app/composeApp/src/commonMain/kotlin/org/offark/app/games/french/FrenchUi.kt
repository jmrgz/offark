package org.offark.app.games.french

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.stringResource
import org.offark.app.games.cards.CardBack
import org.offark.app.games.cards.CardCaption
import org.offark.app.generated.resources.*

/*
 * Cards of the French deck drawn with shapes and text: no images, no third-party artwork, no emoji glyphs
 * (♥ may turn into a coloured emoji on some phones). The face is a light card in both themes, slightly dimmed
 * in dark mode (like the Spanish deck in cards/CardsUi.kt); the back, table and highlights follow the theme.
 */

val FRENCH_RED = Color(0xFFC62828)
val FRENCH_BLACK = Color(0xFF1C1B1F)

fun frenchSuitColor(suit: Int): Color = if (suit == HEARTS || suit == DIAMONDS) FRENCH_RED else FRENCH_BLACK

/** Card height for a width (French cards are about 5:7). */
fun frenchHeight(width: Dp): Dp = width * 1.4f

@Composable
fun frenchSuitName(suit: Int): String = stringResource(
    when (suit) { SPADES -> Res.string.fcards_spades; HEARTS -> Res.string.fcards_hearts; DIAMONDS -> Res.string.fcards_diamonds; else -> Res.string.fcards_clubs },
)

/** The short label on the card corner: A, 2…10, J Q K (V D R in French). */
@Composable
fun frenchRankLabel(rank: Int): String =
    stringResource(Res.string.fcards_ranks).split(',').map { it.trim() }.getOrNull(rank - 1) ?: rank.toString()

/** «queen of spades», for screen readers and the game log. */
@Composable
fun frenchCardName(c: FCard): String {
    if (c.hidden) return stringResource(Res.string.cards_back)
    val rank = when (c.r) {
        1 -> stringResource(Res.string.fcards_ace)
        11 -> stringResource(Res.string.fcards_jack)
        12 -> stringResource(Res.string.fcards_queen)
        13 -> stringResource(Res.string.fcards_king)
        else -> c.r.toString()
    }
    return stringResource(Res.string.fcards_name, rank, frenchSuitName(c.s))
}

/** «Q♠»-style short text with the suit drawn: for labels next to text. */
@Composable
fun FrenchSuitIcon(suit: Int, modifier: Modifier = Modifier, color: Color = frenchSuitColor(suit)) {
    Canvas(modifier) { drawFrenchSuit(suit, color) }
}

fun DrawScope.drawFrenchSuit(suit: Int, color: Color) = frenchSuitIn(suit, color, 0f, 0f, size.width, size.height)

/** The suit in the box ([l], [t], [w], [h]). */
internal fun DrawScope.frenchSuitIn(suit: Int, color: Color, l: Float, t: Float, w: Float, h: Float) {
    when (suit) {
        HEARTS -> drawPath(heart(l, t, w, h, flip = false), color)
        SPADES -> {
            drawPath(heart(l, t, w, h * 0.82f, flip = true), color)
            drawPath(triangle(l + w * 0.5f, t + h * 0.55f, l + w * 0.68f, t + h, l + w * 0.32f, t + h), color)
        }
        DIAMONDS -> {
            val p = Path().apply {
                moveTo(l + w * 0.5f, t)
                lineTo(l + w * 0.9f, t + h * 0.5f)
                lineTo(l + w * 0.5f, t + h)
                lineTo(l + w * 0.1f, t + h * 0.5f)
                close()
            }
            drawPath(p, color)
        }
        else -> {
            val r = minOf(w, h) * 0.22f
            drawCircle(color, r, Offset(l + w * 0.5f, t + h * 0.26f))
            drawCircle(color, r, Offset(l + w * 0.27f, t + h * 0.56f))
            drawCircle(color, r, Offset(l + w * 0.73f, t + h * 0.56f))
            drawRect(color, Offset(l + w * 0.42f, t + h * 0.3f), Size(w * 0.16f, h * 0.35f))
            drawPath(triangle(l + w * 0.5f, t + h * 0.5f, l + w * 0.68f, t + h, l + w * 0.32f, t + h), color)
        }
    }
}

private fun triangle(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float) = Path().apply {
    moveTo(x0, y0)
    lineTo(x1, y1)
    lineTo(x2, y2)
    close()
}

/** A heart filling the box, point down (or up when [flip], for the spade). */
private fun heart(l: Float, t: Float, w: Float, h: Float, flip: Boolean): Path {
    fun y(v: Float) = if (flip) t + h - v * h else t + v * h
    return Path().apply {
        moveTo(l + w * 0.5f, y(1f))
        cubicTo(l + w * 0.1f, y(0.72f), l - w * 0.02f, y(0.42f), l + w * 0.08f, y(0.2f))
        cubicTo(l + w * 0.18f, y(0.0f), l + w * 0.44f, y(0.0f), l + w * 0.5f, y(0.24f))
        cubicTo(l + w * 0.56f, y(0.0f), l + w * 0.82f, y(0.0f), l + w * 0.92f, y(0.2f))
        cubicTo(l + w * 1.02f, y(0.42f), l + w * 0.9f, y(0.72f), l + w * 0.5f, y(1f))
        close()
    }
}

@Composable
private fun isDark() = MaterialTheme.colorScheme.surface.luminance() < 0.5f

/**
 * A French card face up (or its back when hidden). The corner shows rank and suit side by side at the top, so
 * a card half covered in a column (patience) still reads. The middle (FrenchFaces.kt) has the pips in the
 * standard layout and drawn figures for J, Q, K; a small or covered card shows one big pip. [selected] lifts and outlines it; [dim] greys a card
 * that cannot be played now; [onClick] makes it a touch target.
 */
@Composable
fun FrenchCardFace(
    card: FCard,
    modifier: Modifier = Modifier,
    width: Dp = 56.dp,
    height: Dp = frenchHeight(width),
    selected: Boolean = false,
    dim: Boolean = false,
    lift: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    if (card.hidden) { CardBack(modifier.size(width, height), width); return }
    val shape = RoundedCornerShape(6.dp)
    val name = frenchCardName(card)
    val face = if (isDark()) Color(0xFFE8E6E1) else Color(0xFFFFFFFF)
    val color = frenchSuitColor(card.s)
    val border = if (selected) MaterialTheme.colorScheme.primary else Color(0xFF8D8A85)
    var m = modifier
        .then(if (selected && lift) Modifier.offset(y = (-8).dp) else Modifier)
        .alpha(if (dim) 0.45f else 1f)
        .size(width, height)
        .clip(shape)
        .background(face)
        .border(if (selected) 3.dp else 1.dp, border, shape)
    if (onClick != null) m = m.clickable(onClick = onClick)
    m = m.semantics { contentDescription = name }
    val label = frenchRankLabel(card.r)
    val fs = maxOf(13f, width.value * 0.3f)
    Box(m) {
        Row(Modifier.align(Alignment.TopStart).padding(start = 3.dp, top = 1.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = color, fontSize = fs.sp, lineHeight = (fs * 1.1f).sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            FrenchSuitIcon(card.s, Modifier.padding(start = 1.dp).size((fs * 0.8f).dp))
        }
        // The middle: the pips in the standard layout and drawn figures when the card is big enough and not
        // covered; otherwise one big pip.
        if (height >= width) {
            val full = width >= 44.dp && height >= width * 1.3f
            Canvas(Modifier.fillMaxSize()) { drawFrenchFace(card, full) }
        }
    }
}

/**
 * The player's hand: tap a card to play or select it. Cards [playable] refuses are dimmed and do nothing.
 * Wraps on narrow phones (13 cards make two or three rows).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FrenchHand(
    cards: List<FCard>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    playable: (FCard) -> Boolean = { true },
    selected: Set<FCard> = emptySet(),
    width: Dp = 52.dp,
    onTap: (FCard) -> Unit,
) {
    FlowRow(
        modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (c in cards) {
            val ok = enabled && playable(c)
            FrenchCardFace(c, width = width, selected = c in selected, dim = enabled && !ok, onClick = if (ok) ({ onTap(c) }) else null)
        }
    }
}

/** Face-up cards in a row that wraps (table, a player's cards in twenty-one). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FrenchRow(cards: List<FCard>, modifier: Modifier = Modifier, width: Dp = 48.dp, dim: Boolean = false) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (c in cards) FrenchCardFace(c, width = width, dim = dim)
    }
}

/** An empty place for a card (a free cell, a foundation, an empty column). */
@Composable
fun FrenchSlot(width: Dp, height: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit = {}) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier.size(width, height).clip(shape).border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), shape),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** The cards of a trick, each with who played it; the [winner] (if known) stands out. */
@Composable
fun FrenchTrick(trick: List<FCard>, leader: Int, n: Int, winner: Int, name: (Int) -> String, width: Dp = 52.dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        trick.forEachIndexed { i, c ->
            val seat = (leader + i) % n
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                FrenchCardFace(c, width = width, dim = winner >= 0 && seat != winner)
                CardCaption(name(seat), width, strong = seat == winner)
            }
        }
    }
}
