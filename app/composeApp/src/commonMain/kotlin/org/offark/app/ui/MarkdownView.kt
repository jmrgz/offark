package org.offark.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.data.ContentRepository
import org.offark.app.data.Guide
import org.offark.app.data.Library
import org.offark.app.generated.resources.Res
import org.offark.app.generated.resources.block_coming_soon
import org.offark.app.generated.resources.image_error
import org.offark.app.markdown.Align
import org.offark.app.markdown.InlineParser
import org.offark.app.markdown.ListItem
import org.offark.app.markdown.MdBlock
import org.offark.app.markdown.SpeechText
import org.offark.app.data.StepPictoMatcher
import org.offark.app.tools.ui.PictoImage
import org.offark.app.generated.resources.easy_listen_step
import org.offark.app.generated.resources.listen_stop
import org.offark.app.generated.resources.ic_stop
import org.offark.app.generated.resources.ic_volume
import org.jetbrains.compose.resources.painterResource
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import org.offark.app.platform.rasterizeSvg

/** Everything a block needs to render: the guide (for relative paths), language and link handler. */
class MdContext(
    val guide: Guide,
    val lang: String,
    val inline: InlineParser,
    val library: Library,
    val onGuide: (String) -> Unit,
    val onPlanSummary: (String) -> Unit,
    /** F39 "Lectura fácil" on: steps as cards with a pictogram and tap-to-listen. Null = normal view. */
    val easy: EasyRead? = null,
)

/** What the "Lectura fácil" view needs: the pictogram rules (null while loading) and the step reader (null without a voice). */
class EasyRead(val matcher: StepPictoMatcher?, val speaker: StepSpeaker?, val pictoWord: (String) -> String?)

@Composable
fun rememberInlineParser(onLink: (String) -> Unit): InlineParser {
    val scheme = MaterialTheme.colorScheme
    return remember(scheme, onLink) { InlineParser(scheme.primary, scheme.surfaceVariant, onLink) }
}

@Composable
fun MdBlockView(block: MdBlock, ctx: MdContext, modifier: Modifier = Modifier, auto: Boolean = true) {
    val easy = ctx.easy
    when (block) {
        is MdBlock.Heading -> {
            val style = when (block.level) {
                1 -> MaterialTheme.typography.headlineMedium
                2 -> MaterialTheme.typography.titleLarge
                3 -> MaterialTheme.typography.titleMedium
                else -> MaterialTheme.typography.titleSmall
            }
            Text(
                ctx.inline.parse(block.text), style = style,
                color = if (block.level <= 2) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = modifier.padding(top = (if (block.level <= 2) 12.dp else 6.dp) * (if (easy != null) 2 else 1)),
            )
        }
        is MdBlock.Paragraph ->
            if (easy != null) EasyStep(block.text, block.picto, auto, null, emptyList(), ctx, easy, modifier)
            else Text(ctx.inline.parse(block.text), style = MaterialTheme.typography.bodyLarge, modifier = modifier)
        is MdBlock.ListBlock -> ListView(block, ctx, modifier, auto)
        is MdBlock.Table -> TableView(block, ctx, modifier)
        is MdBlock.Quote -> Row(
            modifier.fillMaxWidth().height(IntrinsicSize.Min)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.tertiaryContainer)
        ) {
            Box(Modifier.width(6.dp).fillMaxHeight().background(MaterialTheme.colorScheme.tertiary))
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                block.blocks.forEach { MdBlockView(it, ctx, auto = auto) }
            }
        }
        is MdBlock.Code -> when (block.info.lowercase()) {
            "calculator" -> CalculatorCard(block.text, modifier)
            "decision" -> DecisionCard(block.text, ctx, modifier)
            "form" -> FormCard(block.text, ctx, modifier)
            "", "text", "txt", "plain" -> Text(
                block.text,
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodyMedium,
                modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .horizontalScroll(rememberScrollState()).padding(12.dp),
            )
            // decision, form and any future block type: neutral placeholder, never crash
            else -> ComingSoonCard(modifier)
        }
        is MdBlock.Image -> DiagramImage(ctx.guide, block.src, block.alt, ctx.lang, modifier)
        MdBlock.Rule -> HorizontalDivider(modifier.padding(vertical = 8.dp))
    }
}

@Composable
private fun ListView(block: MdBlock.ListBlock, ctx: MdContext, modifier: Modifier, auto: Boolean) {
    val easy = ctx.easy
    val gap = when {
        block.items.any { it.task } -> 2.dp
        easy != null -> 14.dp
        else -> 6.dp
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        block.items.forEachIndexed { idx, item ->
            if (item.task) TaskItemView(item, ctx)
            else if (easy != null) EasyStep(
                item.text, item.picto, auto, if (block.ordered) "${block.start + idx}" else null, item.children, ctx, easy,
            )
            else Row {
                val marker = if (block.ordered) "${block.start + idx}." else "•"
                Text(
                    marker,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.End,
                    modifier = Modifier.widthIn(min = if (block.ordered) 30.dp else 18.dp).padding(end = 8.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (item.text.isNotEmpty()) Text(ctx.inline.parse(item.text), style = MaterialTheme.typography.bodyLarge)
                    item.children.forEach { MdBlockView(it, ctx, auto = auto) }
                }
            }
        }
    }
}

/**
 * F39 "Lectura fácil": one step as a card. Pictogram on the left (only when one clearly fits, see
 * [StepPictoMatcher]), the step number above it, bigger line spacing and a short measure, and a large
 * "listen" button; tapping anywhere on the card reads the step aloud (again = stop).
 */
@Composable
private fun EasyStep(
    markdown: String,
    explicit: String?,
    auto: Boolean,
    number: String?,
    children: List<MdBlock>,
    ctx: MdContext,
    easy: EasyRead,
    modifier: Modifier = Modifier,
) {
    val picto = remember(markdown, explicit, auto, easy.matcher) { easy.matcher?.forStep(markdown, explicit, auto) }
    val speech = remember(markdown) { SpeechText.forStep(markdown) }
    val speaker = easy.speaker?.takeIf { speech.isNotEmpty() }
    val playing = speaker != null && speaker.speaking == speech
    val listenLabel = stringResource(if (playing) Res.string.listen_stop else Res.string.easy_listen_step)
    val scheme = MaterialTheme.colorScheme
    val body = MaterialTheme.typography.bodyLarge.let { it.copy(fontSize = it.fontSize * 1.1f, lineHeight = it.fontSize * 1.75f) }
    Surface(
        color = if (playing) scheme.secondaryContainer else scheme.surfaceContainer,
        contentColor = if (playing) scheme.onSecondaryContainer else scheme.onSurface,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
            .then(if (speaker != null) Modifier.clickable(onClickLabel = listenLabel) { speaker.toggle(speech) } else Modifier),
    ) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (picto != null || number != null) Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.width(72.dp),
            ) {
                if (number != null) Text(
                    number, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                    color = if (playing) scheme.onSecondaryContainer else scheme.primary,
                )
                if (picto != null) PictoImage(
                    picto, contentDescription = easy.pictoWord(picto),
                    modifier = Modifier.size(72.dp).border(1.dp, scheme.outlineVariant, RoundedCornerShape(12.dp)),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(ctx.inline.parse(markdown), style = body, modifier = Modifier.widthIn(max = 520.dp))
                children.forEach { MdBlockView(it, ctx, auto = auto) }
            }
            if (speaker != null) FilledTonalIconButton(
                onClick = { speaker.toggle(speech) },
                modifier = Modifier.size(52.dp),
            ) {
                Icon(painterResource(if (playing) Res.drawable.ic_stop else Res.drawable.ic_volume), listenLabel, modifier = Modifier.size(26.dp))
            }
        }
    }
}

@Composable
private fun TaskItemView(item: ListItem, ctx: MdContext) {
    val checked = AppSettings.isChecked(ctx.guide.id, item.text)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp))
            .clickable { AppSettings.setChecked(ctx.guide.id, item.text, !checked) }
            .padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { AppSettings.setChecked(ctx.guide.id, item.text, it) })
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            val text = ctx.inline.parse(item.text)
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge.copy(
                    textDecoration = if (checked) TextDecoration.LineThrough else null,
                ),
                color = if (checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            item.children.forEach { MdBlockView(it, ctx) }
        }
    }
}

@Composable
private fun TableView(block: MdBlock.Table, ctx: MdContext, modifier: Modifier) {
    val border = MaterialTheme.colorScheme.outlineVariant
    // Column weights: proportional to content length, clamped so no column collapses.
    val weights = remember(block) {
        List(block.header.size) { c ->
            val len = (listOf(block.header[c]) + block.rows.map { it[c] }).maxOf { it.length }
            len.coerceIn(6, 40).toFloat()
        }
    }
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).border(1.dp, border, RoundedCornerShape(8.dp))
    ) {
        TableRow(block.header, block.aligns, weights, ctx, header = true)
        block.rows.forEachIndexed { i, row ->
            HorizontalDivider(color = border)
            TableRow(row, block.aligns, weights, ctx, header = false, zebra = i % 2 == 1)
        }
    }
}

@Composable
private fun TableRow(cells: List<String>, aligns: List<Align>, weights: List<Float>, ctx: MdContext, header: Boolean, zebra: Boolean = false) {
    val bg = when {
        header -> MaterialTheme.colorScheme.primaryContainer
        zebra -> MaterialTheme.colorScheme.surfaceContainer
        else -> Color.Transparent
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(bg)) {
        cells.forEachIndexed { c, cell ->
            if (c > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
            Text(
                ctx.inline.parse(cell),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (header) FontWeight.Bold else null,
                color = if (header) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                textAlign = when (aligns.getOrNull(c)) {
                    Align.CENTER -> TextAlign.Center
                    Align.END -> TextAlign.End
                    else -> TextAlign.Start
                },
                modifier = Modifier.weight(weights[c]).padding(horizontal = 8.dp, vertical = 8.dp),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// SVG diagrams
// ---------------------------------------------------------------------------

private val viewBoxRe = Regex("""viewBox\s*=\s*"\s*([-\d.]+)[\s,]+([-\d.]+)[\s,]+([\d.]+)[\s,]+([\d.]+)\s*"""")
private val svgOpenRe = Regex("""<svg\b[^>]*>""")

/** Aspect ratio (w/h) from viewBox or width/height attributes. */
internal fun svgAspect(svg: String): Float {
    viewBoxRe.find(svg)?.let { m ->
        val w = m.groupValues[3].toFloatOrNull(); val h = m.groupValues[4].toFloatOrNull()
        if (w != null && h != null && w > 0 && h > 0) return w / h
    }
    val open = svgOpenRe.find(svg)?.value ?: return 1f
    val w = Regex("""\bwidth="([\d.]+)""").find(open)?.groupValues?.get(1)?.toFloatOrNull()
    val h = Regex("""\bheight="([\d.]+)""").find(open)?.groupValues?.get(1)?.toFloatOrNull()
    return if (w != null && h != null && h > 0) w / h else 1f
}

/** Forces explicit pixel width/height on the root element (keeps viewBox for scaling). */
internal fun svgWithSize(svg: String, w: Int, h: Int): String {
    val m = svgOpenRe.find(svg) ?: return svg
    var open = m.value.replace(Regex("""\s(width|height)="[^"]*""""), "")
    if (!open.contains("viewBox")) {
        // no viewBox: nothing to scale from; keep original
        return svg
    }
    open = open.replaceFirst("<svg", """<svg width="$w" height="$h"""")
    return svg.substring(0, m.range.first) + open + svg.substring(m.range.last + 1)
}

@Composable
fun DiagramImage(guide: Guide, src: String, alt: String, lang: String, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val maxW = with(density) { minOf(maxWidth, 640.dp).toPx() }.toInt().coerceAtLeast(1)
        var bitmap by remember(src, lang, maxW) { mutableStateOf<ImageBitmap?>(null) }
        var aspect by remember(src) { mutableStateOf(1.2f) }
        var failed by remember(src, lang) { mutableStateOf(false) }
        LaunchedEffect(src, lang, maxW) {
            val svg = ContentRepository.translatedSvg(guide, src, lang)
            if (svg == null) { failed = true; return@LaunchedEffect }
            aspect = svgAspect(svg)
            val h = (maxW / aspect).toInt().coerceAtLeast(1)
            val bmp = rasterizeSvg(svgWithSize(svg, maxW, h), maxW, h)
            if (bmp == null) failed = true else bitmap = bmp
        }
        // Diagrams are drawn for a white background: keep them on white in dark mode too.
        // Night mode: invert to red-on-black so the screen never flashes white.
        val night = LocalAppTheme.current == AppTheme.NIGHT
        Surface(
            color = if (night) Color.Black else Color.White,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
        ) {
            val bmp = bitmap
            when {
                bmp != null -> Image(
                    bmp, contentDescription = alt,
                    contentScale = ContentScale.Fit,
                    colorFilter = if (night) NightDiagramFilter else null,
                    modifier = Modifier.fillMaxWidth().aspectRatio(aspect).padding(6.dp),
                )
                failed -> Text(
                    stringResource(Res.string.image_error) + if (alt.isNotBlank()) "\n$alt" else "",
                    color = Color(0xFF333333),
                    modifier = Modifier.padding(16.dp),
                )
                else -> Spacer(Modifier.fillMaxWidth().aspectRatio(aspect))
            }
        }
    }
}

/** Collects all task-list items in a document (for progress). */
fun collectTasks(blocks: List<MdBlock>): List<ListItem> = buildList {
    fun visit(bs: List<MdBlock>) {
        for (b in bs) when (b) {
            is MdBlock.ListBlock -> b.items.forEach { if (it.task) add(it); visit(it.children) }
            is MdBlock.Quote -> visit(b.blocks)
            else -> {}
        }
    }
    visit(blocks)
}

@Composable
internal fun ComingSoonCard(modifier: Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            stringResource(Res.string.block_coming_soon),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
    }
}

/** Luminance inverted into the red channel only: white paper -> black, dark ink -> red. */
internal val NightDiagramFilter = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -0.30f, -0.59f, -0.11f, 0f, 255f,
            0f, 0f, 0f, 0f, 0f,
            0f, 0f, 0f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )
    )
)
