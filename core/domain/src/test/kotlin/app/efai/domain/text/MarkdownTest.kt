package app.efai.domain.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class MarkdownTest {

    /** The answer seen on a real phone: a 3-column pipe table with <br> inside cells. */
    @Test
    fun pipeTableWithBrBecomesTableBlock() {
        val md = """
            Hız karşılaştırması
            | Özellik | YOLO | R-CNN (Fast R-CNN, Faster R-CNN) |
            |---------|------|--------------------------------|
            | Mimari | Tek aşamalı (single-stage) | İki aşamalı (region proposal + classification) |
            | Neden hızlı? | 1. Tüm görüntü tek ağdan geçer.<br>2. Bölge önerisi adımı yok. | 1. RPN için ayrı ağ.<br/>2. ROI-pooling. |
            Sonuç: YOLO daha hızlıdır.
        """.trimIndent()
        val blocks = Markdown.parse(md)
        assertEquals(3, blocks.size)
        assertIs<MdBlock.Para>(blocks[0])
        val t = assertIs<MdBlock.Table>(blocks[1])
        assertEquals(listOf("Özellik", "YOLO", "R-CNN (Fast R-CNN, Faster R-CNN)"), t.header)
        assertEquals(2, t.rows.size)
        assertEquals("1. Tüm görüntü tek ağdan geçer.\n2. Bölge önerisi adımı yok.", t.rows[1][1])
        assertEquals("1. RPN için ayrı ağ.\n2. ROI-pooling.", t.rows[1][2])
        assertEquals("Sonuç: YOLO daha hızlıdır.", (blocks[2] as MdBlock.Para).text)
        assertFalse(blocks.toString().contains("<br"))
    }

    @Test
    fun shortRowsArePaddedAndEscapedPipesKept() {
        val t = Markdown.parse("| a | b | c |\n|:--|:-:|--:|\n| x \\| y | z |") .single() as MdBlock.Table
        assertEquals(listOf("x | y", "z", ""), t.rows.single())
    }

    @Test
    fun leakedHtmlIsMappedOrRemoved() {
        val p = Markdown.parse("Bu <b>önemli</b> ve <i>ince</i>, <span style=\"x\">etiket</span> &amp; <code>kod</code>").single() as MdBlock.Para
        assertEquals("Bu **önemli** ve *ince*, etiket & `kod`", p.text)
        val s = Markdown.parse("<script>alert(1)</script>Merhaba").single() as MdBlock.Para
        assertFalse("<" in s.text)
    }

    @Test
    fun codeBlocksStayVerbatim() {
        val c = Markdown.parse("```html\n<div>|a|b|</div>\n```").single() as MdBlock.Code
        assertEquals("<div>|a|b|</div>", c.text)
        assertEquals("html", c.language)
    }

    @Test
    fun headingsListsQuotesAndRules() {
        val b = Markdown.parse("## Başlık\n- bir\n2) iki\n> alıntı\n---\n#etiket değil")
        assertEquals(MdBlock.Heading(2, "Başlık"), b[0])
        assertEquals(MdBlock.Bullet("•", "bir", 0), b[1])
        assertEquals(MdBlock.Bullet("2.", "iki", 0), b[2])
        assertEquals(MdBlock.Quote("alıntı"), b[3])
        assertEquals(MdBlock.Rule, b[4])
        assertTrue(b[5] is MdBlock.Para) // "#etiket" without a space is not a heading
    }

    @Test
    fun aRowWithoutSeparatorStaysText() {
        // While streaming, the separator line may not have arrived yet.
        assertIs<MdBlock.Para>(Markdown.parse("| a | b |").single())
    }
}
