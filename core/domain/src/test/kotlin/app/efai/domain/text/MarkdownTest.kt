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

    /** What the copy button puts on the clipboard: exactly the text between the fences. */
    @Test
    fun codeKeepsIndentTabsTrailingSpacesBlankLinesAndUnicode() {
        val code = "fun main() {\n\tval s = \"çğıöşü — 日本 🚀\"  \n\n    println(s)\n}\n"
        val c = Markdown.parse("Önce:\n```kotlin\n$code```\nSonra.")[1] as MdBlock.Code
        assertEquals(code.removeSuffix("\n"), c.text)
        assertEquals("kotlin", c.language)
    }

    @Test
    fun fenceNestedInListDropsOnlyTheFenceIndent() {
        val md = "1. Kur:\n   ```bash\n   ./gradlew build\n     --info\n   ```\n2. Bitti"
        val b = Markdown.parse(md)
        val c = b[1] as MdBlock.Code
        assertEquals("./gradlew build\n  --info", c.text)
        assertEquals("bash", c.language)
        assertEquals(MdBlock.Bullet("2.", "Bitti", 0), b[2])
    }

    @Test
    fun longerFenceCanContainShorterFencesAndTildesWork() {
        val inner = "```kotlin\nval x = 1\n```"
        val c = Markdown.parse("````markdown\n$inner\n````").single() as MdBlock.Code
        assertEquals(inner, c.text)
        assertEquals("markdown", c.language)
        val t = Markdown.parse("~~~\n```\n~~~").single() as MdBlock.Code
        assertEquals("```", t.text)
        // A fence with an info string never closes a block.
        val k = Markdown.parse("```\na\n```js\nb\n```").single() as MdBlock.Code
        assertEquals("a\n```js\nb", k.text)
    }

    @Test
    fun multipleCodeBlocksAndUnclosedStreamingBlock() {
        val b = Markdown.parse("```py\na = 1\n```\nmetin\n```js\nlet b = 2")
        assertEquals(MdBlock.Code("a = 1", "py"), b[0])
        assertEquals(MdBlock.Para("metin"), b[1])
        assertEquals(MdBlock.Code("let b = 2", "js"), b[2])
        // Inline triple backticks on one line are not a fence.
        assertIs<MdBlock.Para>(Markdown.parse("```kod```").single())
    }

    @Test
    fun linksAreOnlyHttpAndSkipTrailingPunctuation() {
        val t = "Bak: [Kotlin](https://kotlinlang.org/docs/(x)) ve https://developer.android.com/x, sonra."
        val md = Markdown.linkAt(t, t.indexOf('['))!!
        assertEquals("Kotlin", md.label)
        assertEquals("https://kotlinlang.org/docs/(x)", md.url)
        val bare = Markdown.linkAt(t, t.indexOf("https://dev"))!!
        assertEquals("https://developer.android.com/x", bare.url)
        assertEquals(bare.url.length, bare.length)
        assertEquals("https://a.b/c", Markdown.linkAt("(https://a.b/c)", 1)!!.url)
        assertEquals(null, Markdown.linkAt("[x](javascript:alert(1))", 0))
        assertEquals(null, Markdown.linkAt("ahttps://a.b", 1))
        assertEquals(null, Markdown.linkAt("https://", 0))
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
