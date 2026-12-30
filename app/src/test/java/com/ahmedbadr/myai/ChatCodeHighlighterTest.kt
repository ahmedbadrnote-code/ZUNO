package com.ahmedbadr.myai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatCodeHighlighterTest {
    private fun tokens(code: String, language: String) =
        ChatCodeHighlighter.tokenize(code, language)

    private fun has(code: String, language: String, text: String, type: CodeTokenType): Boolean {
        val spans = tokens(code, language)
        return spans.any { code.substring(it.start, it.end) == text && it.type == type }
    }

    @Test
    fun tokenizesKotlinAnnotationsKeywordsTypesStringsCommentsAndNumbers() {
        val code = """
            @Composable
            fun greet(name: String) {
                val message = "Hello"
                val count = 42L // return 99
                /* fun hidden() */
            }
        """.trimIndent()
        assertTrue(has(code, "kotlin", "@Composable", CodeTokenType.TYPE_OR_ANNOTATION))
        assertTrue(has(code, "kotlin", "fun", CodeTokenType.KEYWORD))
        assertTrue(has(code, "kotlin", "val", CodeTokenType.KEYWORD))
        assertTrue(has(code, "kotlin", "String", CodeTokenType.TYPE_OR_ANNOTATION))
        assertTrue(has(code, "kotlin", "\"Hello\"", CodeTokenType.STRING))
        assertTrue(has(code, "kotlin", "// return 99", CodeTokenType.COMMENT))
        assertTrue(has(code, "kotlin", "/* fun hidden() */", CodeTokenType.COMMENT))
        assertTrue(has(code, "kotlin", "42L", CodeTokenType.NUMBER))
    }

    @Test
    fun tokenizesPythonJsonSqlAndXmlProfiles() {
        val python = "def greet():\n    return '''hello\nworld'''\n# return 4"
        assertTrue(has(python, "python", "def", CodeTokenType.KEYWORD))
        assertTrue(has(python, "python", "return", CodeTokenType.KEYWORD))
        assertTrue(has(python, "python", "'''hello\nworld'''", CodeTokenType.STRING))
        assertTrue(has(python, "python", "# return 4", CodeTokenType.COMMENT))

        val json = """{"name":"Zuno","count":12,"enabled":true,"removed":false,"value":null}"""
        assertTrue(has(json, "json", "\"name\"", CodeTokenType.STRING))
        assertTrue(has(json, "json", "\"Zuno\"", CodeTokenType.STRING))
        assertTrue(has(json, "json", "12", CodeTokenType.NUMBER))
        assertTrue(has(json, "json", "true", CodeTokenType.KEYWORD))
        assertTrue(has(json, "json", "false", CodeTokenType.KEYWORD))
        assertTrue(has(json, "json", "null", CodeTokenType.KEYWORD))

        val sql = "select name FROM users where id = 7 -- select 8"
        assertTrue(has(sql, "sql", "select", CodeTokenType.KEYWORD))
        assertTrue(has(sql, "sql", "FROM", CodeTokenType.KEYWORD))
        assertTrue(has(sql, "sql", "where", CodeTokenType.KEYWORD))
        assertTrue(has(sql, "sql", "-- select 8", CodeTokenType.COMMENT))

        val xml = """<TextView android:text="Hi" /> <!-- comment -->"""
        assertTrue(has(xml, "xml", "TextView", CodeTokenType.KEYWORD))
        assertTrue(has(xml, "xml", "android:text", CodeTokenType.TYPE_OR_ANNOTATION))
        assertTrue(has(xml, "xml", "\"Hi\"", CodeTokenType.STRING))
        assertTrue(has(xml, "xml", "<!-- comment -->", CodeTokenType.COMMENT))
    }

    @Test
    fun stringsAndCommentsHavePriorityOverKeywordsAndNumbers() {
        val code = "\"return 123\" // fun 456\n/* val 789 */"
        val spans = tokens(code, "kotlin")
        assertTrue(spans.none {
            it.type == CodeTokenType.KEYWORD && code.substring(it.start, it.end) in setOf("return", "fun", "val")
        })
        assertTrue(spans.none {
            it.type == CodeTokenType.NUMBER && code.substring(it.start, it.end) in setOf("123", "456", "789")
        })
        assertEquals(3, spans.size)
    }

    @Test
    fun unterminatedStringsAndCommentsSafelyConsumeTheRemainder() {
        val stringCode = "val message = \"return 42"
        val stringSpans = tokens(stringCode, "kotlin")
        assertTrue(stringSpans.any {
            it.type == CodeTokenType.STRING && stringCode.substring(it.start, it.end) == "\"return 42"
        })

        val commentCode = "fun main() { /* return 42"
        val commentSpans = tokens(commentCode, "kotlin")
        assertTrue(commentSpans.any {
            it.type == CodeTokenType.COMMENT && commentCode.substring(it.start, it.end) == "/* return 42"
        })
    }

    @Test
    fun spansAreStrictlySortedNonOverlappingAndInBounds() {
        val samples = listOf(
            "fun main() { val x = 0xFF; println(\"Hi\") // done\n}",
            "def f(x): return x + 12 # tail",
            """{"x": 1, "ok": true}""",
            """<div class="x">Text</div>"""
        )
        val languages = listOf("kotlin", "python", "json", "html")
        samples.zip(languages).forEach { (code, language) ->
            val spans = tokens(code, language)
            var previousEnd = 0
            spans.forEach { span ->
                assertTrue(span.start >= 0)
                assertTrue(span.start < span.end)
                assertTrue(span.end <= code.length)
                assertTrue(span.start >= previousEnd)
                previousEnd = span.end
            }
        }
    }

    @Test
    fun rejectsInputAboveSafetyCap() {
        val oversized = "x".repeat(ChatCodeHighlighter.MAX_HIGHLIGHT_LENGTH + 1)
        assertTrue(tokens(oversized, "kotlin").isEmpty())
    }

    @Test
    fun isolateRtlRunsForLtrDisplayReturnsUnchangedForPureLtrCode() {
        val code = "fun main() { val count = 3 }"
        val originalTokens = ChatCodeHighlighter.tokenize(code, "kotlin")
        val isolated = ChatCodeHighlighter.isolateRtlRunsForLtrDisplay(code, originalTokens)

        assertEquals(code, isolated.text)
        assertEquals(originalTokens, isolated.tokens)
        assertTrue(!isolated.text.contains('\u2067'))
        assertTrue(!isolated.text.contains('\u2069'))
    }

    @Test
    fun isolateRtlRunsForLtrDisplayWrapsArabicRunsAndPreservesRemappedTokens() {
        val code = "while محاولات < 3:\n    # تشغيل العملية\n    محاولات = 0"
        val originalTokens = ChatCodeHighlighter.tokenize(code, "python")
        val isolated = ChatCodeHighlighter.isolateRtlRunsForLtrDisplay(code, originalTokens)
        val display = isolated.text

        assertTrue(display.contains("while \u2067محاولات\u2069 < 3:"))
        assertTrue(display.contains("# \u2067تشغيل العملية\u2069"))
        assertTrue(display.contains("\u2067محاولات\u2069 = 0"))
        assertTrue(!display.contains("\u2067while"))
        assertTrue(!display.contains("\u2067 < 3:"))

        var previousEnd = 0
        isolated.tokens.forEach { span ->
            assertTrue(span.start >= 0)
            assertTrue(span.start < span.end)
            assertTrue(span.end <= display.length)
            assertTrue(span.start >= previousEnd)
            previousEnd = span.end
        }
        assertTrue(isolated.tokens.any {
            it.type == CodeTokenType.KEYWORD && display.substring(it.start, it.end) == "while"
        })
        assertEquals(2, isolated.tokens.count {
            it.type == CodeTokenType.NUMBER && display.substring(it.start, it.end) in setOf("3", "0")
        })
        assertTrue(isolated.tokens.any {
            it.type == CodeTokenType.COMMENT && display.substring(it.start, it.end).startsWith("#")
        })
    }
}