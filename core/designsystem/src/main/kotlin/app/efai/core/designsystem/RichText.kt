package app.efai.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.efai.domain.text.Markdown
import app.efai.domain.text.MdBlock

/**
 * Safe Markdown renderer for answers. Parsing lives in [Markdown] (core:domain, unit-tested):
 * headings, lists, quotes, rules, code blocks and pipe tables; leaked HTML is mapped or removed.
 * Nothing is executed and no link is opened automatically.
 *
 * Tables are laid out for a phone: up to two columns as a compact grid, three or more as one card
 * per row (first cell as the card title, then "column: value" lines), so wide comparisons stay
 * readable without sideways scrolling.
 */
@Composable
fun RichText(markdown: String, modifier: Modifier = Modifier, color: Color = EfAiColors.text, selectable: Boolean = true) {
    val blocks = remember(markdown) { Markdown.parse(markdown) }
    val content: @Composable () -> Unit = {
        Column(modifier) {
            for (b in blocks) when (b) {
                is MdBlock.Code -> CodeBlock(b)
                is MdBlock.Heading -> Text(
                    inlineThemed(b.text),
                    style = if (b.level <= 2) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                    color = color,
                    modifier = Modifier.padding(top = 10.dp, bottom = 2.dp).semantics { heading() },
                )
                is MdBlock.Bullet -> Row(Modifier.padding(start = (4 + b.indent * 14).dp, top = 2.dp, bottom = 2.dp)) {
                    Text(
                        b.marker,
                        style = MaterialTheme.typography.bodyLarge,
                        color = EfAiColors.textMuted,
                        modifier = Modifier.widthIn(min = 18.dp).padding(end = 6.dp),
                    )
                    Text(inlineThemed(b.text), style = MaterialTheme.typography.bodyLarge, color = color)
                }
                is MdBlock.Para -> Text(
                    inlineThemed(b.text),
                    style = MaterialTheme.typography.bodyLarge,
                    color = color,
                    modifier = Modifier.padding(vertical = 3.dp),
                )
                is MdBlock.Quote -> Row(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(IntrinsicSize.Min)) {
                    // A quiet rule at the start instead of a tinted box: one surface per message.
                    Box(Modifier.width(2.dp).fillMaxHeight().background(EfAiColors.outline))
                    Text(
                        inlineThemed(b.text),
                        style = MaterialTheme.typography.bodyLarge,
                        color = EfAiColors.textMuted,
                        modifier = Modifier.padding(start = 12.dp, top = 2.dp, bottom = 2.dp),
                    )
                }
                MdBlock.Rule -> HorizontalDivider(Modifier.padding(vertical = 8.dp), color = EfAiColors.outline)
                is MdBlock.Table -> MdTable(b, color)
            }
        }
    }
    if (selectable) SelectionContainer { content() } else content()
}

@Composable
private fun MdTable(t: MdBlock.Table, color: Color) {
    val shape = RoundedCornerShape(12.dp)
    if (t.header.size <= 2) {
        Column(Modifier.padding(vertical = 6.dp).fillMaxWidth().clip(shape).border(1.dp, EfAiColors.outline, shape)) {
            Row(Modifier.fillMaxWidth().background(EfAiColors.text.copy(alpha = 0.09f)).padding(horizontal = 12.dp, vertical = 8.dp)) {
                t.header.forEach { h ->
                    Text(inlineThemed(h), Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.labelLarge, color = EfAiColors.textMuted)
                }
            }
            t.rows.forEachIndexed { idx, r ->
                if (idx > 0) HorizontalDivider(color = EfAiColors.outline.copy(alpha = 0.5f))
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    r.forEach { c -> Text(inlineThemed(c), Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium, color = color) }
                }
            }
        }
        return
    }
    // Wide tables become a flat list of records split by hairlines, not a stack of nested cards.
    Column(Modifier.padding(vertical = 6.dp).fillMaxWidth()) {
        t.rows.forEachIndexed { idx, r ->
            if (idx > 0) HorizontalDivider(color = EfAiColors.outline)
            Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                Text(inlineThemed(r.firstOrNull().orEmpty()), style = MaterialTheme.typography.titleSmall, color = color)
                for (c in 1 until t.header.size) {
                    val v = r.getOrElse(c) { "" }
                    if (v.isBlank()) continue
                    // The label is bolded here, so drop the model's own emphasis markers from it.
                    val h = t.header[c].replace("**", "").replace("__", "").trim('*', '_', ' ', ':')
                    Text(
                        inlineThemed(if (h.isEmpty()) v else "**$h:** $v"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = color,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

private const val CODE_PREVIEW_LINES = 120

/**
 * A fenced code block: language label and a "Copy code" button in a header that is not part of
 * the selectable text, then the code with horizontal scrolling for long lines. The button copies
 * exactly [MdBlock.Code.text] (no fences, no label) and says whether it worked. Very long blocks
 * show a preview first so a huge answer cannot stall the list; copying always takes all of it.
 */
@Composable
private fun CodeBlock(b: MdBlock.Code) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var result by remember(b.text) { mutableStateOf<Boolean?>(null) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val lineCount = remember(b.text) { b.text.count { it == '\n' } + 1 }
    val shown = remember(b.text, expanded) {
        if (expanded || lineCount <= CODE_PREVIEW_LINES) b.text
        else b.text.split('\n').take(CODE_PREVIEW_LINES).joinToString("\n")
    }
    val clipLabel = stringResource(R.string.code_block_label)
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.padding(vertical = 6.dp).fillMaxWidth().clip(shape).background(EfAiColors.panelSunken).border(1.dp, EfAiColors.outline.copy(alpha = 0.6f), shape)) {
        DisableSelection {
            Row(
                Modifier.fillMaxWidth().background(EfAiColors.panelRaised).padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    b.language.ifBlank { clipLabel },
                    style = MaterialTheme.typography.labelMedium,
                    color = EfAiColors.textMuted,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                )
                val status = when (result) {
                    true -> stringResource(R.string.code_copied)
                    false -> stringResource(R.string.copy_failed)
                    null -> stringResource(R.string.code_copy)
                }
                TextButton(
                    onClick = {
                        scope.launch {
                            result = clipboard.copyPlainText(clipLabel, b.text)
                            delay(2_000)
                            result = null
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    colors = ButtonDefaults.textButtonColors(contentColor = if (result == false) EfAiColors.danger else EfAiColors.gold),
                ) {
                    Icon(
                        when (result) { true -> Icons.Filled.Check; false -> Icons.Filled.ErrorOutline; null -> Icons.Filled.ContentCopy },
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(status, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        Text(
            shown,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodyMedium,
            color = EfAiColors.text,
            softWrap = false,
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(10.dp),
        )
        if (lineCount > CODE_PREVIEW_LINES) {
            DisableSelection {
                TextButton(onClick = { expanded = !expanded }, modifier = Modifier.padding(start = 4.dp)) {
                    Text(
                        if (expanded) stringResource(R.string.code_show_less)
                        else stringResource(R.string.code_show_all, lineCount),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

/** Theme colours for inline markup; the defaults suit the dark default theme. */
data class InlineStyle(val link: Color = Color(0xFFE7D5B1), val codeBackground: Color = Color(0xFF1A2140)) {
    val links = TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline))
}

/** [inline] in the current theme's colours. */
@Composable
fun inlineThemed(text: String): AnnotatedString {
    val style = InlineStyle(EfAiColors.gold, EfAiColors.panelRaised)
    return inline(text, style)
}

/**
 * Inline **bold**, *italic*, `code` and http(s) links (`[label](url)` or a bare URL). Links open
 * only when the user taps them. Unmatched markers are shown literally.
 */
fun inline(text: String, style: InlineStyle = InlineStyle()): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        val link = if (text[i] == '[' || text[i] == 'h' || text[i] == 'H') Markdown.linkAt(text, i) else null
        if (link != null) {
            withLink(LinkAnnotation.Url(link.url, style.links)) { append(link.label) }
            i += link.length
            continue
        }
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) { withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(inline(text.substring(i + 2, end), style)) }; i = end + 2 }
                else { append("**"); i += 2 }
            }
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = style.codeBackground)) { append(text.substring(i + 1, end)) }
                    i = end + 1
                } else { append('`'); i++ }
            }
            text[i] == '*' && i + 1 < text.length && text[i + 1] != ' ' -> {
                val end = text.indexOf('*', i + 1)
                if (end > i + 1) { withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(inline(text.substring(i + 1, end), style)) }; i = end + 1 }
                else { append('*'); i++ }
            }
            else -> { append(text[i]); i++ }
        }
    }
}
