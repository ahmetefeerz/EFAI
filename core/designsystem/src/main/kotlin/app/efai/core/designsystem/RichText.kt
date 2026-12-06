package app.efai.core.designsystem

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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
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
                is MdBlock.Code -> Text(
                    b.text,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodyMedium,
                    color = EfAiColors.text,
                    softWrap = false,
                    modifier = Modifier
                        .padding(vertical = 6.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF060914))
                        .horizontalScroll(rememberScrollState())
                        .padding(10.dp),
                )
                is MdBlock.Heading -> Text(
                    inline(b.text),
                    style = if (b.level <= 2) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                    color = EfAiColors.gold,
                    modifier = Modifier.padding(top = 10.dp, bottom = 2.dp).semantics { heading() },
                )
                is MdBlock.Bullet -> Row(Modifier.padding(start = (4 + b.indent * 14).dp, top = 2.dp, bottom = 2.dp)) {
                    Text(
                        b.marker,
                        style = MaterialTheme.typography.bodyLarge,
                        color = EfAiColors.textMuted,
                        modifier = Modifier.widthIn(min = 18.dp).padding(end = 6.dp),
                    )
                    Text(inline(b.text), style = MaterialTheme.typography.bodyLarge, color = color)
                }
                is MdBlock.Para -> Text(
                    inline(b.text),
                    style = MaterialTheme.typography.bodyLarge,
                    color = color,
                    modifier = Modifier.padding(vertical = 3.dp),
                )
                is MdBlock.Quote -> Text(
                    inline(b.text),
                    style = MaterialTheme.typography.bodyLarge,
                    color = EfAiColors.textMuted,
                    modifier = Modifier
                        .padding(vertical = 4.dp)
                        .fillMaxWidth()
                        .background(Color(0x14FFFFFF), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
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
            Row(Modifier.fillMaxWidth().background(Color(0x22FFFFFF)).padding(horizontal = 12.dp, vertical = 8.dp)) {
                t.header.forEach { h ->
                    Text(inline(h), Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.labelLarge, color = EfAiColors.gold)
                }
            }
            t.rows.forEachIndexed { idx, r ->
                if (idx > 0) HorizontalDivider(color = EfAiColors.outline.copy(alpha = 0.5f))
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    r.forEach { c -> Text(inline(c), Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium, color = color) }
                }
            }
        }
        return
    }
    Column(Modifier.padding(vertical = 6.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        t.rows.forEach { r ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(Color(0x14FFFFFF))
                    .border(1.dp, EfAiColors.outline, shape)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(inline(r.firstOrNull().orEmpty()), style = MaterialTheme.typography.titleSmall, color = EfAiColors.gold)
                for (c in 1 until t.header.size) {
                    val v = r.getOrElse(c) { "" }
                    if (v.isBlank()) continue
                    // The label is bolded here, so drop the model's own emphasis markers from it.
                    val h = t.header[c].replace("**", "").replace("__", "").trim('*', '_', ' ', ':')
                    Text(
                        inline(if (h.isEmpty()) v else "**$h:** $v"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = color,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

/** Inline **bold**, *italic*, `code`. Unmatched markers are shown literally. */
fun inline(text: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) { withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text.substring(i + 2, end)) }; i = end + 2 }
                else { append("**"); i += 2 }
            }
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Color(0xFF1A2140))) { append(text.substring(i + 1, end)) }
                    i = end + 1
                } else { append('`'); i++ }
            }
            text[i] == '*' && i + 1 < text.length && text[i + 1] != ' ' -> {
                val end = text.indexOf('*', i + 1)
                if (end > i + 1) { withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(text.substring(i + 1, end)) }; i = end + 1 }
                else { append('*'); i++ }
            }
            else -> { append(text[i]); i++ }
        }
    }
}
