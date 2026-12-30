package com.ahmedbadr.myai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatMathFormatterTest {
    @Test fun formatsArithmeticOperatorsAndComplexity() {
        assertEquals("7 × 8", ChatMathFormatter.formatLatexToUnicode("7 \\times 8"))
        assertEquals("7 × 7 + 7 = 56", ChatMathFormatter.formatLatexToUnicode("7 \\times 7 + 7 = 56"))
        assertEquals("6 × 7", ChatMathFormatter.formatLatexToUnicode("6 \\times 7"))
        assertEquals("O(1)", ChatMathFormatter.formatLatexToUnicode("O(1)"))
    }
    @Test fun formatsFractionsAndRootsRecursively() {
        assertEquals("1/2", ChatMathFormatter.formatLatexToUnicode("\\frac{1}{2}"))
        assertEquals("(a + b)/(c + d)", ChatMathFormatter.formatLatexToUnicode("\\frac{a+b}{c+d}"))
        assertEquals("√2", ChatMathFormatter.formatLatexToUnicode("\\sqrt{2}"))
        assertEquals("√(a + b)", ChatMathFormatter.formatLatexToUnicode("\\sqrt{a+b}"))
    }
    @Test fun formatsGreekRelationsArrowsAndSets() {
        assertEquals("α + β = π", ChatMathFormatter.formatLatexToUnicode("\\alpha + \\beta = \\pi"))
        assertEquals("≤ ≥ ≠ ≈ ⇒", ChatMathFormatter.formatLatexToUnicode("\\le \\ge \\neq \\approx \\implies"))
        assertEquals("∀ x ∈ ℝ", ChatMathFormatter.formatLatexToUnicode("\\forall x \\in \\mathbb{R}"))
    }
    @Test fun formatsSuperscriptsSubscriptsAndDegrees() {
        assertEquals("x² + y² = r²", ChatMathFormatter.formatLatexToUnicode("x^2 + y^2 = r^2"))
        assertEquals("10⁻³", ChatMathFormatter.formatLatexToUnicode("10^{-3}"))
        assertEquals("aₙ₊₁", ChatMathFormatter.formatLatexToUnicode("a_{n+1}"))
        assertEquals("90°", ChatMathFormatter.formatLatexToUnicode("90^\\circ"))
    }
    @Test fun wrapsInlineMathInLtrIsolation() {
        val value = ChatMathFormatter.formatInlineMathForDisplay("7 \\times 8")
        assertEquals(ChatMathFormatter.LRI, value.first())
        assertEquals(ChatMathFormatter.PDI, value.last())
        assertEquals("7${ChatMathFormatter.NBSP}×${ChatMathFormatter.NBSP}8", value.substring(1, value.lastIndex))
    }
    @Test
    fun protectsSpacesInsideShortInlineEquations() {
        listOf("7 \\times 7 + 7 = 56", "7 \\times 8").forEach { latex ->
            val value = ChatMathFormatter.formatInlineMathForDisplay(latex)
            val content = value.substring(1, value.lastIndex)
            assertTrue(content.contains(ChatMathFormatter.NBSP))
            assertTrue(' ' !in content)
            assertTrue(value.startsWith(ChatMathFormatter.LRI))
            assertTrue(value.endsWith(ChatMathFormatter.PDI))
        }
    }

    @Test
    fun protectsSlashAndHyphenWithoutAddingBoundaryJoiners() {
        listOf("\\frac{1}{2}", "\\frac{a+b}{c+d}", "a - b").forEach { latex ->
            val formatted = ChatMathFormatter.formatInlineMathForDisplay(latex)
            val content = formatted.substring(1, formatted.lastIndex)
            assertTrue(content.contains(ChatMathFormatter.WORD_JOINER))
            assertTrue(content.first() != ChatMathFormatter.WORD_JOINER)
            assertTrue(content.last() != ChatMathFormatter.WORD_JOINER)
            assertTrue(
                content.indices.filter { content[it] == '/' || content[it] == '-' }.all { index ->
                    index > 0 && index < content.lastIndex &&
                        content[index - 1] == ChatMathFormatter.WORD_JOINER &&
                        content[index + 1] == ChatMathFormatter.WORD_JOINER
                }
            )
        }
        val negative = ChatMathFormatter.formatInlineMathForDisplay("-5")
        assertEquals(ChatMathFormatter.LRI, negative.first())
        assertEquals(ChatMathFormatter.PDI, negative.last())
        assertEquals("-${ChatMathFormatter.WORD_JOINER}5", negative.substring(1, negative.lastIndex))
        assertEquals("1/2", ChatMathFormatter.formatLatexToUnicode("\\frac{1}{2}"))
        assertEquals("(a + b)/(c + d)", ChatMathFormatter.formatLatexToUnicode("\\frac{a+b}{c+d}"))
        assertEquals("-5", ChatMathFormatter.formatLatexToUnicode("-5"))
        assertEquals("a - b", ChatMathFormatter.formatLatexToUnicode("a - b"))
    }

    @Test
    fun protectsTheExactTwentyFourCharacterBoundaryOnly() {
        val atBoundary = "aaaa + bb + cc + dd + ee"
        val overBoundary = "aaaaa + bb + cc + dd + ee"
        assertEquals(24, ChatMathFormatter.formatLatexToUnicode(atBoundary).length)
        assertEquals(25, ChatMathFormatter.formatLatexToUnicode(overBoundary).length)
        val protected = ChatMathFormatter.formatInlineMathForDisplay(atBoundary)
        assertTrue(protected.contains(ChatMathFormatter.NBSP))
        assertFalse(protected.contains(' '))
        val unchanged = ChatMathFormatter.formatInlineMathForDisplay(overBoundary)
        assertTrue(unchanged.contains(' '))
        assertFalse(unchanged.contains(ChatMathFormatter.NBSP))
        assertFalse(unchanged.contains(ChatMathFormatter.WORD_JOINER))
    }

    @Test
    fun leavesLongInlineEquationsFullyBreakable() {
        val latex = "a + b + c + d + e + f + g = 100"
        val formatted = ChatMathFormatter.formatInlineMathForDisplay(latex)
        val content = formatted.substring(1, formatted.lastIndex)
        assertTrue(content.contains(' '))
        assertFalse(content.contains(ChatMathFormatter.NBSP))
        assertFalse(content.contains(ChatMathFormatter.WORD_JOINER))
    }

    @Test fun currencyAndEscapedDollarSignsAreNotMath() {
        listOf("\$50", "Costs \$5 to \$10", "\$5-\$10", "(\$5, \$10)", "\\\$7 \\times 8\\\$").forEach { value ->
            assertNull(ChatMathFormatter.findInlineMathEnd(value, value.indexOf('\$').coerceAtLeast(0)))
        }
    }

    @Test
    fun parsesArabicConversationMathThroughBlockAndInlinePipelines() {
        val examples = listOf(
            "(مثلاً \$7 \\times 8\$)" to 1,
            "(مثل \$7 \\times 7 + 7 = 56\$)" to 1,
            "(مثل \$6 \\times 7\$ أو \$7 \\times 8\$)" to 2
        )
        examples.forEach { (line, expectedMathCount) ->
            val block = ChatMarkdownParser.parse(line).filterIsInstance<MarkdownBlock.Paragraph>().single()
            val blockMath = parseInlineMarkdown(block.text).filterIsInstance<InlineMarkdownNode.Math>()
            assertEquals(expectedMathCount, blockMath.size)

            val inlineMath = parseInlineMarkdown(line).filterIsInstance<InlineMarkdownNode.Math>()
            assertEquals(expectedMathCount, inlineMath.size)
            inlineMath.forEach { math ->
                assertTrue(math.displayText.startsWith(ChatMathFormatter.LRI))
                assertTrue(math.displayText.endsWith(ChatMathFormatter.PDI))
                assertTrue(math.displayText.length > 2)
                assertEquals(ChatMathFormatter.formatInlineMathForDisplay(math.rawLatex), math.displayText)
            }
        }
    }

    @Test
    fun formatsDegreeVariantsAndPreservesEscapedBraces() {
        assertEquals("90°", ChatMathFormatter.formatLatexToUnicode("90^\\circ"))
        assertEquals("90°", ChatMathFormatter.formatLatexToUnicode("90^{\\circ}"))
        assertEquals("45 °", ChatMathFormatter.formatLatexToUnicode("45 ^ {\\circ}"))
        assertEquals("{a, b}", ChatMathFormatter.formatLatexToUnicode("\\{a, b\\}"))
    }

    @Test
    fun normalizesBinarySignsWithoutChangingUnaryOrUnicodeScriptSigns() {
        assertEquals("a + b", ChatMathFormatter.formatLatexToUnicode("a+b"))
        assertEquals("c + d", ChatMathFormatter.formatLatexToUnicode("c+d"))
        assertEquals("-5", ChatMathFormatter.formatLatexToUnicode("-5"))
        assertEquals("(-5)", ChatMathFormatter.formatLatexToUnicode("(-5)"))
        assertEquals("= -3", ChatMathFormatter.formatLatexToUnicode("= -3"))
        assertEquals("aₙ₊₁", ChatMathFormatter.formatLatexToUnicode("a_{n+1}"))
        assertEquals("10⁻³", ChatMathFormatter.formatLatexToUnicode("10^{-3}"))
    }

    @Test
    fun malformedAndPartialStreamingMathNeverThrowsOrRunsAway() {
        val partialInputs = listOf(
            "\\frac{a", "\\frac{a}{", "\\sqrt{", "\\sqrt[3",
            "x^{2", "a_{n", "\\", "\$7 \\times"
        )
        partialInputs.forEach { input ->
            val formatted = ChatMathFormatter.formatLatexToUnicode(input)
            assertTrue("Unexpectedly large output for: $input", formatted.length < input.length * 8 + 128)
            ChatMathFormatter.formatInlineMathForDisplay(input)
            ChatMathFormatter.findInlineMathEnd(input, 0)
        }
        assertNull(ChatMathFormatter.findInlineMathEnd("\$7 \\times", 0))
    }

    @Test
    fun deeplyNestedFractionsRespectFormatterRecursionLimit() {
        val deeplyNested = buildString {
            repeat(80) { append("\\frac{") }
            append('1')
            repeat(80) { append("}{1}") }
        }
        assertTrue(ChatMathFormatter.formatLatexToUnicode(deeplyNested).length < 10_000)
    }

}