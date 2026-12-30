package com.ahmedbadr.myai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatMarkdownParserTest {
    @Test
    fun parsesHeadingsAndParagraphs() {
        val blocks = ChatMarkdownParser.parse("# Title\n\nFirst line\nsecond line")
        assertEquals(MarkdownBlock.Heading(1, "Title"), blocks[0])
        assertEquals(MarkdownBlock.Paragraph("First line second line"), blocks[1])
    }

    @Test
    fun parsesFencedCodeAndKeepsItsContentsVerbatim() {
        val blocks = ChatMarkdownParser.parse("Before\n\n```kotlin\nfun main() {\n  println(\"Hi\")\n}\n```")
        val code = blocks.filterIsInstance<MarkdownBlock.Code>().single()
        assertEquals("kotlin", code.language)
        assertEquals("fun main() {\n  println(\"Hi\")\n}", code.text)
    }

    @Test
    fun parsesOrderedAndUnorderedLists() {
        val blocks = ChatMarkdownParser.parse("- first\n- second\n\n1. third\n2. fourth")
        val lists = blocks.filterIsInstance<MarkdownBlock.BulletList>()
        assertEquals(listOf("first", "second"), lists[0].items)
        assertTrue(!lists[0].ordered)
        assertEquals(listOf("third", "fourth"), lists[1].items)
        assertTrue(lists[1].ordered)
    }

    @Test
    fun parsesPipeTables() {
        val blocks = ChatMarkdownParser.parse("| Name | Value |\n| --- | :---: |\n| Alpha | 1 |\n| Beta | 2 |")
        val table = blocks.filterIsInstance<MarkdownBlock.Table>().single()
        assertEquals(listOf("Name", "Value"), table.headers)
        assertEquals(listOf(listOf("Alpha", "1"), listOf("Beta", "2")), table.rows)
    }

    @Test
    fun parsesQuotesAndHorizontalRules() {
        val blocks = ChatMarkdownParser.parse("> quoted\n> text\n\n---")
        assertEquals(MarkdownBlock.Quote("quoted\ntext"), blocks[0])
        assertEquals(MarkdownBlock.Divider, blocks[1])
    }

    @Test
    fun emptyInputProducesNoBlocks() {
        assertTrue(ChatMarkdownParser.parse("  \n").isEmpty())
    }

    @Test
    fun parsesNestedListsPreservingIndentAndOriginalNumbers() {
        val blocks = ChatMarkdownParser.parse("- parent\n  - child\n    3. nested three\n4. top four")
            .filterIsInstance<MarkdownBlock.BulletList>()
        assertEquals(listOf("parent", "child", "nested three"), blocks[0].items)
        assertEquals(
            listOf(
                MarkdownListItem("parent", 0, null),
                MarkdownListItem("child", 1, null),
                MarkdownListItem("nested three", 2, 3)
            ),
            blocks[0].structuredItems
        )
        assertEquals(listOf(MarkdownListItem("top four", 0, 4)), blocks[1].structuredItems)
        assertTrue(blocks[1].ordered)
    }

    @Test
    fun splitsMixedTopLevelListTypes() {
        val blocks = ChatMarkdownParser.parse("- first\n2. second\n- third")
            .filterIsInstance<MarkdownBlock.BulletList>()
        assertEquals(3, blocks.size)
        assertTrue(!blocks[0].ordered)
        assertTrue(blocks[1].ordered)
        assertTrue(!blocks[2].ordered)
    }

    @Test
    fun escapedPipesStayInsideTableCells() {
        val table = ChatMarkdownParser.parse("| Name | Value |\n| --- | --- |\n| A\\|B | C |")
            .filterIsInstance<MarkdownBlock.Table>().single()
        assertEquals(listOf("A|B", "C"), table.rows.single())
    }

    @Test
    fun distinguishesClosedAndUnclosedCodeFencesAndSupportsTildes() {
        val blocks = ChatMarkdownParser.parse("```kotlin\nval x = 1\n```\n\n~~~text\nopen")
            .filterIsInstance<MarkdownBlock.Code>()
        assertTrue(blocks[0].isClosed)
        assertEquals("kotlin", blocks[0].language)
        assertTrue(!blocks[1].isClosed)
        assertEquals("text", blocks[1].language)
    }

    @Test
    fun detectsStrongRtlDirectionAfterNeutralMarkdownPrefixes() {
        assertTrue(isRtlDominantText("مرحبا بالعالم"))
        assertTrue(isRtlDominantText("**مرحبا** بالعالم"))
        assertTrue(isRtlDominantText("1. مرحبا"))
        assertTrue(!isRtlDominantText("Hello world"))
        assertTrue(!isRtlDominantText("123 !!!"))
    }

    @Test
    fun inlineParserProtectsSnakeCaseAndValidatesLinks() {
        assertEquals(
            listOf(InlineMarkdownNode.Text("selected_account_id")),
            parseInlineMarkdown("selected_account_id")
        )
        assertEquals(
            listOf(
                InlineMarkdownNode.Link("site", "https://example.com"),
                InlineMarkdownNode.Text(" [bad](javascript:alert(1))")
            ),
            parseInlineMarkdown("[site](https://example.com) [bad](javascript:alert(1))")
        )
    }

    @Test
    fun inlineParserSupportsNestedStylesAndCode() {
        assertEquals(
            listOf(
                InlineMarkdownNode.Styled(
                    InlineMarkdownStyle.BOLD_ITALIC,
                    listOf(InlineMarkdownNode.Text("bold italic"))
                )
            ),
            parseInlineMarkdown("***bold italic***")
        )
        assertEquals(
            listOf(
                InlineMarkdownNode.Styled(
                    InlineMarkdownStyle.BOLD,
                    listOf(InlineMarkdownNode.Code("x * y"))
                )
            ),
            parseInlineMarkdown("**`x * y`**")
        )
    }

    @Test
    fun inlineParserUnescapesMarkdownPunctuation() {
        assertEquals(
            listOf(InlineMarkdownNode.Text("*literal* and _plain_")),
            parseInlineMarkdown("\\*literal\\* and \\_plain\\_")
        )
    }

    @Test
    fun detectsRtlForArabicItemsStartingWithInlineCodeOrEnglishIdentifiers() {
        assertTrue(isRtlDominantText("`password`: ده الرقم اللي سيد عرفه بذكائه"))
        assertTrue(isRtlDominantText("password: ده الرقم اللي سيد عرفه بذكائه"))
        assertTrue(isRtlDominantText("https://example.com شرح سريع بالعربي"))
    }

    @Test
    fun keepsEnglishDominantSentencesLtrWhenContainingArabicInlineCode() {
        assertTrue(!isRtlDominantText("Use `مرحبا` as the default greeting"))
        assertTrue(!isRtlDominantText("[site](https://example.com) Read the documentation carefully"))
    }
    @Test
    fun inlineMathIsIsolatedAndPreservesArabicRtlDetection() {
        val nodes = parseInlineMarkdown("مثلاً \$7 \\times 8\$ ثم \$7 \\times 7 + 7 = 56\$")
        val math = nodes.filterIsInstance<InlineMarkdownNode.Math>()
        assertEquals(2, math.size)
        assertTrue(math.all { it.displayText.first() == ChatMathFormatter.LRI && it.displayText.last() == ChatMathFormatter.PDI })
        assertTrue(isRtlDominantText("مثلاً \$7 \\times 8\$ ثم شرح بالعربي"))
    }
    @Test
    fun inlineDoubleDollarMathAndSubscriptsAreParsedBeforeItalicMarkers() {
        val doubleDollar = parseInlineMarkdown("التعقيد \$\$O(1)\$\$ ممتاز")
        assertEquals(1, doubleDollar.filterIsInstance<InlineMarkdownNode.Math>().size)
        val subscript = parseInlineMarkdown("\$a_1 + a_2\$")
        assertEquals("a₁${ChatMathFormatter.NBSP}+${ChatMathFormatter.NBSP}a₂", subscript.filterIsInstance<InlineMarkdownNode.Math>().single().displayText.removeSurrounding(ChatMathFormatter.LRI.toString(), ChatMathFormatter.PDI.toString()))
    }
    @Test
    fun mathRemainsVerbatimInsideFencedAndInlineCode() {
        val fenced = ChatMarkdownParser.parse("```text\n\$7 \\times 8\$\n```").filterIsInstance<MarkdownBlock.Code>().single()
        assertEquals("\$7 \\times 8\$", fenced.text)
        val inline = parseInlineMarkdown("`\$7 \\times 8\$`").single() as InlineMarkdownNode.Code
        assertEquals("\$7 \\times 8\$", inline.text)
    }
    @Test
    fun parsesClosedAndStreamingDisplayMathBlocks() {
        val closed = ChatMarkdownParser.parse("\$\$\n7 \\times 8\n\$\$").filterIsInstance<MarkdownBlock.Math>().single()
        assertTrue(closed.isClosed)
        assertEquals("7 × 8", closed.formatted)
        val streaming = ChatMarkdownParser.parse("\$\$\n7 \\times 8").filterIsInstance<MarkdownBlock.Math>().single()
        assertTrue(!streaming.isClosed)
    }
}
