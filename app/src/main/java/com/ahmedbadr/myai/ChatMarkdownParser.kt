package com.ahmedbadr.myai

data class MarkdownListItem(
    val text: String,
    val indentLevel: Int = 0,
    val markerNumber: Int? = null
)

sealed interface MarkdownBlock {
    data class Paragraph(val text: String) : MarkdownBlock
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Code(val language: String, val text: String, val isClosed: Boolean = true) : MarkdownBlock
    data class Math(val rawLatex: String, val formatted: String, val isClosed: Boolean = true) : MarkdownBlock
    data class BulletList(
        val ordered: Boolean,
        val items: List<String>,
        val structuredItems: List<MarkdownListItem> = items.mapIndexed { idx, text ->
            MarkdownListItem(text, 0, if (ordered) idx + 1 else null)
        }
    ) : MarkdownBlock
    data class Quote(val text: String) : MarkdownBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
    data object Divider : MarkdownBlock
}

internal object ChatMarkdownParser {
    fun parse(markdown: String): List<MarkdownBlock> {
        if (markdown.isBlank()) return emptyList()
        val lines = markdown.replace("\r\n", "\n").replace('\r', '\n').lines()
        val blocks = mutableListOf<MarkdownBlock>()
        var index = 0

        fun isTableSeparator(line: String): Boolean {
            val cells = splitTableRow(line)
            return cells.size >= 2 && cells.all { it.matches(Regex(":?-{3,}:?")) }
        }

        fun isListLine(line: String) = LIST_PATTERN.containsMatchIn(line)
        fun isBlockStart(line: String): Boolean =
            fenceOpening(line) != null ||
                line.trimStart().startsWith(36.toChar().toString().repeat(2)) || line.trimStart().startsWith("\\[") ||
                HEADING_PATTERN.containsMatchIn(line) ||
                line.startsWith(">") ||
                isListLine(line) ||
                line.trim().matches(Regex("([-*_])\\1{2,}")) ||
                (line.contains('|') && index + 1 < lines.size && isTableSeparator(lines[index + 1]))

        while (index < lines.size) {
            val line = lines[index]
            if (line.isBlank()) {
                index++
                continue
            }

            val openingFence = fenceOpening(line)
            if (openingFence != null) {
                val language = openingFence.info.trim().takeWhile { !it.isWhitespace() }
                index++
                val code = mutableListOf<String>()
                var closed = false
                while (index < lines.size) {
                    val candidate = lines[index]
                    val closing = fenceClosing(candidate, openingFence.character, openingFence.length)
                    if (closing) {
                        closed = true
                        index++
                        break
                    }
                    code += candidate
                    index++
                }
                blocks += MarkdownBlock.Code(language, code.joinToString("\n"), closed)
                continue
            }

            val trimmedMathLine = line.trim()
            if (trimmedMathLine.startsWith(36.toChar().toString().repeat(2)) || trimmedMathLine.startsWith("\\[")) {
                val isDollar = trimmedMathLine.startsWith(36.toChar().toString().repeat(2))
                val open = if (isDollar) 36.toChar().toString().repeat(2) else "\\["
                val close = if (isDollar) 36.toChar().toString().repeat(2) else "\\]"
                if (trimmedMathLine.length > open.length + close.length && trimmedMathLine.endsWith(close)) {
                    val raw = trimmedMathLine.substring(open.length, trimmedMathLine.length - close.length)
                    if (raw.isNotBlank()) blocks += MarkdownBlock.Math(raw, ChatMathFormatter.formatLatexToUnicode(raw), true)
                    index++
                    continue
                }
                val content = mutableListOf<String>()
                val remainder = trimmedMathLine.removePrefix(open)
                if (remainder.isNotBlank()) content += remainder
                index++
                var closed = false
                while (index < lines.size) {
                    if (lines[index].trim() == close) { closed = true; index++; break }
                    content += lines[index]
                    index++
                }
                val raw = content.joinToString("\n")
                blocks += MarkdownBlock.Math(raw, ChatMathFormatter.formatLatexToUnicode(raw), closed)
                continue
            }

            val heading = HEADING_PATTERN.matchEntire(line)
            if (heading != null) {
                blocks += MarkdownBlock.Heading(heading.groupValues[1].length, heading.groupValues[2].trim())
                index++
                continue
            }

            if (line.trim().matches(Regex("([-*_])\\1{2,}"))) {
                blocks += MarkdownBlock.Divider
                index++
                continue
            }

            if (line.contains('|') && index + 1 < lines.size && isTableSeparator(lines[index + 1])) {
                val headers = splitTableRow(line)
                index += 2
                val rows = mutableListOf<List<String>>()
                while (index < lines.size && lines[index].contains('|') && lines[index].isNotBlank()) {
                    rows += splitTableRow(lines[index])
                    index++
                }
                blocks += MarkdownBlock.Table(headers, rows)
                continue
            }

            if (line.startsWith(">")) {
                val quote = mutableListOf<String>()
                while (index < lines.size && lines[index].startsWith(">")) {
                    quote += lines[index].removePrefix(">").removePrefix(" ")
                    index++
                }
                blocks += MarkdownBlock.Quote(quote.joinToString("\n"))
                continue
            }

            if (isListLine(line)) {
                val first = parseListLine(line)!!
                val topLevelOrdered = first.indentLevel == 0 && first.markerNumber != null
                val structured = mutableListOf<MarkdownListItem>()
                while (index < lines.size && isListLine(lines[index])) {
                    val item = parseListLine(lines[index])!!
                    if (item.indentLevel == 0 && (item.markerNumber != null) != topLevelOrdered) break
                    structured += item
                    index++
                }
                blocks += MarkdownBlock.BulletList(
                    ordered = topLevelOrdered,
                    items = structured.map { it.text },
                    structuredItems = structured
                )
                continue
            }

            val paragraph = mutableListOf<String>()
            while (index < lines.size && lines[index].isNotBlank() && !isBlockStart(lines[index])) {
                paragraph += lines[index].trim()
                index++
            }
            if (paragraph.isNotEmpty()) {
                blocks += MarkdownBlock.Paragraph(paragraph.joinToString(" "))
            } else {
                blocks += MarkdownBlock.Paragraph(lines[index].trim())
                index++
            }
        }
        return blocks
    }

    private data class Fence(val character: Char, val length: Int, val info: String)

    private fun fenceOpening(line: String): Fence? {
        val trimmed = line.dropWhile { it == ' ' }
        if (line.length - trimmed.length > 3 || trimmed.isEmpty()) return null
        val character = trimmed.first()
        if (character != '`' && character != '~') return null
        val length = trimmed.takeWhile { it == character }.length
        if (length < 3) return null
        return Fence(character, length, trimmed.drop(length))
    }

    private fun fenceClosing(line: String, character: Char, minimumLength: Int): Boolean {
        val trimmed = line.dropWhile { it == ' ' }
        if (line.length - trimmed.length > 3 || trimmed.isEmpty()) return false
        val length = trimmed.takeWhile { it == character }.length
        return length >= minimumLength && trimmed.drop(length).isBlank()
    }

    private fun parseListLine(line: String): MarkdownListItem? {
        val match = LIST_PATTERN.matchEntire(line) ?: return null
        val prefix = match.groupValues[1]
        val leadingSpaces = line.takeWhile { it == ' ' || it == '\t' }.sumOf { if (it == '\t') 2 else 1 }
        val marker = ORDERED_MARKER_PATTERN.find(line)?.groupValues?.get(1)?.toIntOrNull()
        return MarkdownListItem(match.groupValues[2].trim(), (leadingSpaces / 2).coerceAtMost(3), marker)
    }

    private fun splitTableRow(line: String): List<String> {
        val source = line.trim().removePrefix("|").let { if (it.endsWith("|") && !it.endsWith("\\|")) it.dropLast(1) else it }
        val cells = mutableListOf<String>()
        val cell = StringBuilder()
        var escaped = false
        for (character in source) {
            when {
                escaped -> {
                    if (character == '|') cell.append('|') else cell.append('\\').append(character)
                    escaped = false
                }
                character == '\\' -> escaped = true
                character == '|' -> {
                    cells += cell.toString().trim()
                    cell.setLength(0)
                }
                else -> cell.append(character)
            }
        }
        if (escaped) cell.append('\\')
        cells += cell.toString().trim()
        return cells
    }

    private val HEADING_PATTERN = Regex("^(#{1,6})\\s+(.+)$")
    private val ORDERED_MARKER_PATTERN = Regex("^\\s*(\\d+)[.)]\\s+")
    private val ORDERED_LIST_PATTERN = Regex("^\\s*\\d+[.)]\\s+")
    private val LIST_PATTERN = Regex("^([ \\t]*(?:[-*+]\\s+|\\d+[.)]\\s+))(.+)$")
}

internal fun isRtlDominantText(text: String): Boolean {
    val withoutInlineCode = text.replace(Regex("`{1,2}[^\\n]*?`{1,2}"), " ")
    val withoutMarkdownLinks = withoutInlineCode.replace(Regex("\\[([^\\]]*)\\]\\([^)]*\\)"), "$1")
    val visibleText = withoutMarkdownLinks.replace(Regex("https?://\\S+"), " ")

    var rtlCount = 0
    var ltrCount = 0
    var firstStrongRtl: Boolean? = null
    var offset = 0
    while (offset < visibleText.length) {
        val codePoint = visibleText.codePointAt(offset)
        offset += Character.charCount(codePoint)
        when (Character.getDirectionality(codePoint)) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE -> {
                rtlCount++
                if (firstStrongRtl == null) firstStrongRtl = true
            }
            Character.DIRECTIONALITY_LEFT_TO_RIGHT,
            Character.DIRECTIONALITY_LEFT_TO_RIGHT_EMBEDDING,
            Character.DIRECTIONALITY_LEFT_TO_RIGHT_OVERRIDE -> {
                ltrCount++
                if (firstStrongRtl == null) firstStrongRtl = false
            }
        }
    }

    return when {
        rtlCount == 0 && ltrCount == 0 -> false
        rtlCount > ltrCount -> true
        ltrCount > rtlCount -> false
        else -> firstStrongRtl == true
    }
}

internal enum class InlineMarkdownStyle { BOLD, ITALIC, BOLD_ITALIC, STRIKETHROUGH }

internal sealed interface InlineMarkdownNode {
    data class Text(val text: String) : InlineMarkdownNode
    data class Code(val text: String) : InlineMarkdownNode
    data class Math(val rawLatex: String, val displayText: String) : InlineMarkdownNode
    data class Link(val label: String, val url: String) : InlineMarkdownNode
    data class Styled(val style: InlineMarkdownStyle, val children: List<InlineMarkdownNode>) : InlineMarkdownNode
}

internal fun isSafeMarkdownLinkUrl(url: String): Boolean {
    val trimmed = url.trim()
    if (!(trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true))) return false
    val authority = trimmed.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
    return authority.isNotBlank() && !authority.startsWith("@") && authority.any { !it.isWhitespace() }
}

internal fun parseInlineMarkdown(source: String): List<InlineMarkdownNode> = parseInline(source, 0)

private fun parseInline(source: String, depth: Int): List<InlineMarkdownNode> {
    val nodes = mutableListOf<InlineMarkdownNode>()
    val text = StringBuilder()
    fun flush() {
        if (text.isNotEmpty()) {
            val value = text.toString()
            if (nodes.lastOrNull() is InlineMarkdownNode.Text) {
                val previous = nodes.removeAt(nodes.lastIndex) as InlineMarkdownNode.Text
                nodes += InlineMarkdownNode.Text(previous.text + value)
            } else nodes += InlineMarkdownNode.Text(value)
            text.setLength(0)
        }
    }
    fun escaped(character: Char) = character in charArrayOf('\\', '*', '_', 96.toChar(), '~', '[', ']', '(', ')', '|')
    var index = 0
    while (index < source.length) {
        val current = source[index]
        if (current == '\\' && index + 1 < source.length && escaped(source[index + 1])) {
            text.append(source[index + 1]); index += 2; continue
        }
        if (current.code == 96) {
            val size = if (index + 1 < source.length && source[index + 1].code == 96) 2 else 1
            val delimiter = 96.toChar().toString().repeat(size)
            val end = source.indexOf(delimiter, index + size)
            if (end >= 0) {
                flush(); nodes += InlineMarkdownNode.Code(source.substring(index + size, end))
                index = end + size; continue
            }
        }
        if (current == '[') {
            val labelEnd = source.indexOf(']', index + 1)
            if (labelEnd > index && labelEnd + 1 < source.length && source[labelEnd + 1] == '(') {
                val urlEnd = source.indexOf(')', labelEnd + 2)
                if (urlEnd > labelEnd) {
                    val url = source.substring(labelEnd + 2, urlEnd).trim()
                    if (isSafeMarkdownLinkUrl(url)) {
                        flush(); nodes += InlineMarkdownNode.Link(source.substring(index + 1, labelEnd), url)
                        index = urlEnd + 1; continue
                    }
                }
            }
        }
        val mathMatch = if (current == '$' || (current == '\\' && index + 1 < source.length && source[index + 1] == '(')) ChatMathFormatter.findInlineMathEnd(source, index) else null
        if (mathMatch != null) {
            flush()
            nodes += InlineMarkdownNode.Math(mathMatch.content, ChatMathFormatter.formatInlineMathForDisplay(mathMatch.content))
            index = mathMatch.endExclusive; continue
        }
        if (depth < 4) {
            val delimiters = listOf("***" to InlineMarkdownStyle.BOLD_ITALIC, "**" to InlineMarkdownStyle.BOLD,
                "~~" to InlineMarkdownStyle.STRIKETHROUGH, "*" to InlineMarkdownStyle.ITALIC, "_" to InlineMarkdownStyle.ITALIC)
            var matched = false
            for ((delimiter, style) in delimiters) {
                if (!source.startsWith(delimiter, index)) continue
                if (delimiter == "_" && index > 0 && source[index - 1].isLetterOrDigit()) continue
                val end = source.indexOf(delimiter, index + delimiter.length)
                if (end <= index + delimiter.length) continue
                if (delimiter == "_" && end + 1 < source.length && source[end + 1].isLetterOrDigit()) continue
                val inner = source.substring(index + delimiter.length, end)
                flush(); nodes += InlineMarkdownNode.Styled(style, parseInline(inner, depth + 1))
                index = end + delimiter.length; matched = true; break
            }
            if (matched) continue
        }
        text.append(current); index++
    }
    flush()
    return nodes
}
