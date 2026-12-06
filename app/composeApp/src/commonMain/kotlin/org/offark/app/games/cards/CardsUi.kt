package org.offark.app.games.cards

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*

/*
 * Cards of the Spanish deck drawn with shapes (SpanishFaces.kt): no images, no third-party artwork. The face is
 * a light card (as real cards are) in both themes, slightly dimmed in dark mode; backs, table and highlights
 * use the theme.
 */

/** Traditional suit colours, dark enough for the light card face. */
fun suitColor(suit: Int): Color = when (suit) {
    OROS -> Color(0xFFB07D00)
    COPAS -> Color(0xFFC62828)
    ESPADAS -> Color(0xFF1E5AA8)
    else -> Color(0xFF2E7D32)
}

@Composable
fun suitName(suit: Int): String = stringResource(
    when (suit) { OROS -> Res.string.cards_oros; COPAS -> Res.string.cards_copas; ESPADAS -> Res.string.cards_espadas; else -> Res.string.cards_bastos },
)

@Composable
fun rankName(rank: Int): String = when (rank) {
    1 -> stringResource(Res.string.cards_as)
    10 -> stringResource(Res.string.cards_sota)
    11 -> stringResource(Res.string.cards_caballo)
    12 -> stringResource(Res.string.cards_rey)
    else -> rank.toString()
}

/** «Rey de oros», «face-down card». */
@Composable
fun cardName(c: Card): String =
    if (c.hidden) stringResource(Res.string.cards_back) else stringResource(Res.string.cards_name, rankName(c.r), suitName(c.s))

/** The suit symbol, drawn: a coin, a cup, a sword or a club. */
@Composable
fun SuitIcon(suit: Int, modifier: Modifier = Modifier) {
    val color = suitColor(suit)
    Canvas(modifier) { drawSuit(suit, color) }
}

private val CardShape = RoundedCornerShape(8.dp)

/** Card height for a given width (Spanish cards are about 2:3). */
fun cardHeight(width: Dp): Dp = width * 1.5f

@Composable
private fun isDark() = MaterialTheme.colorScheme.surface.luminance() < 0.5f

/**
 * A card, face up (or its back when [Card.hidden]). [selected] lifts and outlines it; [dim] greys a card that
 * cannot be played now; [onClick] makes it a touch target. Under 50 dp wide the face is simplified (number and
 * one big pip): a run on the table, a card half covered.
 */
@Composable
fun CardFace(
    card: Card,
    modifier: Modifier = Modifier,
    width: Dp = 60.dp,
    selected: Boolean = false,
    dim: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    if (card.hidden) { CardBack(modifier, width); return }
    val name = cardName(card)
    val face = if (isDark()) Color(0xFFE9E3D3) else Color(0xFFFFFCF2)
    val color = suitColor(card.s)
    val border = if (selected) MaterialTheme.colorScheme.primary else Color(0xFF8D8778)
    var m = modifier
        .then(if (selected) Modifier.offset(y = (-8).dp) else Modifier)
        .alpha(if (dim) 0.45f else 1f)
        .size(width, cardHeight(width))
        .clip(CardShape)
        .background(face)
        .border(if (selected) 3.dp else 1.dp, border, CardShape)
    if (onClick != null) m = m.clickable(onClick = onClick)
    m = m.semantics { contentDescription = name }
    val small = width < 50.dp
    Box(m) {
        Canvas(Modifier.fillMaxSize()) { drawSpanishFace(card, small) }
        val rank = card.r.toString()
        val fs = (width.value * 0.26f).sp
        val pad = if (small) 3.dp else 5.dp
        Text(rank, color = color, fontSize = fs, lineHeight = fs, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.align(Alignment.TopStart).padding(start = pad, top = 2.dp))
        if (!small) Text(rank, color = color, fontSize = fs, lineHeight = fs, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.align(Alignment.BottomEnd).padding(end = pad, bottom = 3.dp))
    }
}

/** The back of a card, in the theme colours. */
@Composable
fun CardBack(modifier: Modifier = Modifier, width: Dp = 60.dp) {
    val bg = MaterialTheme.colorScheme.primary
    val line = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.25f)
    val name = stringResource(Res.string.cards_back)
    Box(
        modifier.size(width, cardHeight(width)).clip(CardShape).background(bg)
            .border(1.dp, MaterialTheme.colorScheme.outline, CardShape)
            .semantics { contentDescription = name },
    ) {
        Canvas(Modifier.fillMaxSize().padding(4.dp)) {
            val step = size.width / 5
            var x = -size.height
            while (x < size.width) {
                drawLine(line, Offset(x, 0f), Offset(x + size.height, size.height), strokeWidth = 2f)
                drawLine(line, Offset(x + size.height, 0f), Offset(x, size.height), strokeWidth = 2f)
                x += step
            }
            drawRoundRect(line, style = Stroke(3f), cornerRadius = CornerRadius(8f))
        }
    }
}

/** A face-down pile with how many cards are left (the deck, or another player's hand). */
@Composable
fun Pile(count: Int, modifier: Modifier = Modifier, width: Dp = 56.dp) {
    Box(modifier, contentAlignment = Alignment.Center) {
        if (count > 0) CardBack(width = width) else Box(
            Modifier.size(width, cardHeight(width)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CardShape),
        )
        Text(
            count.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

/**
 * The player's hand: tap a card to play or select it. Cards that [playable] refuses are dimmed and do nothing.
 * Wraps on narrow phones (a hand of cinquillo can have 20 cards).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HandRow(
    cards: List<Card>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    playable: (Card) -> Boolean = { true },
    selected: Card? = null,
    width: Dp = 60.dp,
    onTap: (Card) -> Unit,
) {
    FlowRow(
        modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (c in cards) {
            val ok = enabled && playable(c)
            CardFace(c, width = width, selected = c == selected, dim = enabled && !ok, onClick = if (ok) ({ onTap(c) }) else null)
        }
    }
}

/** The table: a tinted area where cards are played. */
@Composable
fun TableArea(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.secondaryContainer).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/** A small label under a card on the table (who played it). */
@Composable
fun CardCaption(text: String, width: Dp = 60.dp, strong: Boolean = false) {
    Text(
        text, style = MaterialTheme.typography.labelMedium, maxLines = 1,
        fontWeight = if (strong) FontWeight.Bold else FontWeight.Normal,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.size(width + 16.dp, 20.dp),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}
