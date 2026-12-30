package com.ahmedbadr.myai

internal data class InlineMathMatch(val content: String, val endExclusive: Int)

internal object ChatMathFormatter {
    const val LRI = '\u2066'
    const val PDI = '\u2069'
    const val NBSP = '\u00A0'
    const val WORD_JOINER = '\u2060'
    internal const val SHORT_INLINE_MATH_MAX_LENGTH = 24

    private val symbols = mapOf(
        "times" to "×", "cdot" to "·", "div" to "÷", "pm" to "±", "mp" to "∓", "ast" to "∗", "star" to "★", "circ" to "∘",
        "le" to "≤", "leq" to "≤", "ge" to "≥", "geq" to "≥", "ne" to "≠", "neq" to "≠", "approx" to "≈", "equiv" to "≡", "sim" to "∼", "simeq" to "≃", "cong" to "≅", "propto" to "∝",
        "to" to "→", "rightarrow" to "→", "leftarrow" to "←", "leftrightarrow" to "↔", "Rightarrow" to "⇒", "implies" to "⇒", "Leftarrow" to "⇐", "Leftrightarrow" to "⇔", "iff" to "⇔", "mapsto" to "↦",
        "infty" to "∞", "partial" to "∂", "nabla" to "∇", "sum" to "∑", "prod" to "∏", "int" to "∫", "oint" to "∮", "in" to "∈", "notin" to "∉", "subset" to "⊂", "subseteq" to "⊆", "supset" to "⊃", "supseteq" to "⊇", "cup" to "∪", "cap" to "∩", "emptyset" to "∅", "varnothing" to "∅", "forall" to "∀", "exists" to "∃", "neg" to "¬", "lnot" to "¬", "land" to "∧", "wedge" to "∧", "lor" to "∨", "vee" to "∨", "therefore" to "∴", "because" to "∵",
        "angle" to "∠", "degree" to "°", "perp" to "⊥", "parallel" to "∥", "triangle" to "△", "dots" to "…", "ldots" to "…", "cdots" to "…",
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε", "varepsilon" to "ϵ", "zeta" to "ζ", "eta" to "η", "theta" to "θ", "vartheta" to "ϑ", "iota" to "ι", "kappa" to "κ", "lambda" to "λ", "mu" to "μ", "nu" to "ν", "xi" to "ξ", "omicron" to "ο", "pi" to "π", "rho" to "ρ", "sigma" to "σ", "tau" to "τ", "upsilon" to "υ", "phi" to "φ", "varphi" to "ϕ", "chi" to "χ", "psi" to "ψ", "omega" to "ω",
        "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ", "Xi" to "Ξ", "Pi" to "Π", "Sigma" to "Σ", "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω"
    )
    private val blackboard = mapOf("R" to "ℝ", "N" to "ℕ", "Z" to "ℤ", "Q" to "ℚ", "C" to "ℂ")
    private val superscripts = mapOf('0' to '⁰','1' to '¹','2' to '²','3' to '³','4' to '⁴','5' to '⁵','6' to '⁶','7' to '⁷','8' to '⁸','9' to '⁹','+' to '⁺','-' to '⁻','=' to '⁼','(' to '⁽',')' to '⁾','n' to 'ⁿ','i' to 'ⁱ')
    private val subscripts = mapOf('0' to '₀','1' to '₁','2' to '₂','3' to '₃','4' to '₄','5' to '₅','6' to '₆','7' to '₇','8' to '₈','9' to '₉','+' to '₊','-' to '₋','=' to '₌','(' to '₍',')' to '₎','a' to 'ₐ','e' to 'ₑ','o' to 'ₒ','x' to 'ₓ','h' to 'ₕ','k' to 'ₖ','l' to 'ₗ','m' to 'ₘ','n' to 'ₙ','p' to 'ₚ','s' to 'ₛ','t' to 'ₜ')
    private const val ESCAPED_OPEN_BRACE = '\uE000'
    private const val ESCAPED_CLOSE_BRACE = '\uE001'
    private const val MAX_RECURSION_DEPTH = 32

    private val DEGREE_REGEX = Regex("""\^\s*(?:\{\s*\\circ\s*\}|\\circ)""")
    private val SIZE_COMMAND_REGEX = Regex("""\\(?:left|right|big|Big|bigg|Bigg)\b""")
    private val SPACING_COMMAND_REGEX = Regex("""\\(?:,|;|:|quad|qquad)""")
    private val REPEATED_HORIZONTAL_SPACE_REGEX = Regex("[ \\t]{2,}")
    private val SPACES_AROUND_NEWLINES_REGEX = Regex(" *\\n *")

    fun formatLatexToUnicode(rawLatex: String): String = formatLatexToUnicode(rawLatex, 0)

    private fun formatLatexToUnicode(rawLatex: String, depth: Int): String {
        if (depth >= MAX_RECURSION_DEPTH) return rawLatex.trim()
        val preserved = preserveEscapedBraces(rawLatex.trim())
        val expanded = expandCommands(preserved.replace(DEGREE_REGEX, "°"), depth)
        val cleaned = expanded.replace(SIZE_COMMAND_REGEX, "")
            .replace(SPACING_COMMAND_REGEX, " ").replace("""\!""", "")
            .replace("""\|""", "‖").replace("""\%""", "%")
            .replace("""\$""", "$").replace("""\\""", "; ")
        val scripted = convertScripts(cleaned)
        val withoutGroupingBraces = buildString(scripted.length) {
            scripted.forEach { if (it != '{' && it != '}') append(it) }
        }
        return restoreEscapedBraces(normalizeWhitespace(normalizeBinaryPlusMinus(withoutGroupingBraces)))
    }

    private fun preserveEscapedBraces(input: String): String {
        val out = StringBuilder(input.length)
        var index = 0
        while (index < input.length) {
            if (input[index] == '\\' && index + 1 < input.length &&
                (input[index + 1] == '{' || input[index + 1] == '}')) {
                out.append(if (input[index + 1] == '{') ESCAPED_OPEN_BRACE else ESCAPED_CLOSE_BRACE)
                index += 2
            } else {
                out.append(input[index])
                index++
            }
        }
        return out.toString()
    }

    private fun restoreEscapedBraces(input: String): String =
        input.replace(ESCAPED_OPEN_BRACE, '{').replace(ESCAPED_CLOSE_BRACE, '}')

    private fun normalizeWhitespace(input: String): String =
        SPACES_AROUND_NEWLINES_REGEX.replace(REPEATED_HORIZONTAL_SPACE_REGEX.replace(input, " "), "\n").trim()

    private fun normalizeBinaryPlusMinus(input: String): String {
        val out = StringBuilder(input.length + 8)
        var index = 0
        while (index < input.length) {
            val operator = input[index]
            if (operator != '+' && operator != '-') {
                out.append(operator)
                index++
                continue
            }
            var previous = index - 1
            while (previous >= 0 && input[previous].isWhitespace()) previous--
            var next = index + 1
            while (next < input.length && input[next].isWhitespace()) next++
            val binary = previous >= 0 && next < input.length &&
                isMathOperandBefore(input[previous]) && isMathOperandAfter(input[next])
            if (!binary) {
                out.append(operator)
                index++
                continue
            }
            while (out.isNotEmpty() && out.last().isWhitespace()) out.setLength(out.length - 1)
            out.append(' ').append(operator).append(' ')
            index = next
        }
        return out.toString()
    }

    private fun isMathOperandBefore(character: Char): Boolean =
        character.isLetterOrDigit() || character in '\u2070'..'\u209F' ||
            character == '\u00B2' || character == '\u00B3' || character == '\u00B9' ||
            character == ')' || character == ']' || character == '}'

    private fun isMathOperandAfter(character: Char): Boolean =
        character.isLetterOrDigit() || character in '\u2070'..'\u209F' ||
            character == '\u00B2' || character == '\u00B3' || character == '\u00B9' ||
            character == '(' || character == '[' || character == '√'

    fun formatInlineMathForDisplay(rawLatex: String): String {
        val singleLine = formatLatexToUnicode(rawLatex).replace('\n', ' ')
        val protected = if (singleLine.length <= SHORT_INLINE_MATH_MAX_LENGTH) {
            protectShortInlineMathBreaks(singleLine)
        } else {
            singleLine
        }
        return LRI.toString() + protected + PDI
    }

    private fun protectShortInlineMathBreaks(singleLine: String): String =
        buildString(singleLine.length + 8) {
            singleLine.forEachIndexed { index, ch ->
                when {
                    ch == ' ' -> append(NBSP)
                    ch == '-' || ch == '/' -> {
                        if (isNotEmpty() && last() != WORD_JOINER) append(WORD_JOINER)
                        append(ch)
                        if (index < singleLine.lastIndex) append(WORD_JOINER)
                    }
                    else -> append(ch)
                }
            }
        }

    fun findInlineMathEnd(text: String, startIndex: Int): InlineMathMatch? {
        if (startIndex !in text.indices) return null
        if (text.startsWith("$$", startIndex)) {
            val end = findUnescaped(text, "$$", startIndex + 2, true)
            if (end > startIndex + 2) return text.substring(startIndex + 2, end).takeIf { it.isNotBlank() }?.let { InlineMathMatch(it, end + 2) }
            return null
        }
        if (text.startsWith("\\(", startIndex)) {
            val end = findUnescaped(text, "\\)", startIndex + 2, false)
            if (end > startIndex + 2) return text.substring(startIndex + 2, end).takeIf { it.isNotBlank() }?.let { InlineMathMatch(it, end + 2) }
            return null
        }
        if (text[startIndex] != '$' || isEscaped(text, startIndex)) return null
        if (startIndex + 1 >= text.length || text[startIndex + 1] == '$' || text[startIndex + 1].isWhitespace()) return null
        var end = startIndex + 1
        while (end < text.length) {
            if (text[end] == '\n') return null
            if (text[end] == '$' && !isEscaped(text, end) && !text[end - 1].isWhitespace() &&
                (end + 1 >= text.length || (!text[end + 1].isDigit() && text[end + 1] != '$'))) {
                val content = text.substring(startIndex + 1, end)
                val currencyPair = content.firstOrNull()?.isDigit() == true && (',' in content || '$' in content) &&
                    !content.any { it in "\\+-=*/^_<>" }
                if (content.isNotBlank() && !currencyPair) return InlineMathMatch(content, end + 1)
                return null
            }
            end++
        }
        return null
    }

    private fun findUnescaped(text: String, delimiter: String, from: Int, stopAtNewline: Boolean): Int {
        var i = from
        while (i <= text.length - delimiter.length) {
            if (stopAtNewline && text[i] == '\n') return -1
            if (text.startsWith(delimiter, i) && !isEscaped(text, i)) return i
            i++
        }
        return -1
    }
    private fun isEscaped(text: String, index: Int): Boolean {
        var count = 0
        var i = index - 1
        while (i >= 0 && text[i] == '\\') { count++; i-- }
        return count % 2 == 1
    }

    private fun expandCommands(source: String, depth: Int): String {
        val out = StringBuilder()
        var i = 0
        while (i < source.length) {
            if (source[i] == '\\' && i + 1 < source.length && source[i + 1].isLetter()) {
                var end = i + 1
                while (end < source.length && source[end].isLetter()) end++
                val command = source.substring(i + 1, end)
                if (command in setOf("frac", "dfrac", "tfrac", "sqrt", "text", "mathrm", "mathbf", "mathit", "mathcal", "operatorname", "mathbb")) {
                    var cursor = end
                    var degree: String? = null
                    if (command == "sqrt" && cursor < source.length && source[cursor] == '[') {
                        val close = source.indexOf(']', cursor + 1)
                        if (close >= 0) { degree = source.substring(cursor + 1, close); cursor = close + 1 }
                    }
                    val first = readBrace(source, cursor)
                    if (first != null) {
                        val a = formatLatexToUnicode(first.first, depth + 1)
                        if (command in setOf("frac", "dfrac", "tfrac")) {
                            val second = readBrace(source, first.second)
                            if (second != null) {
                                out.append(wrapFractionPart(a)).append('/').append(wrapFractionPart(formatLatexToUnicode(second.first, depth + 1)))
                                i = second.second; continue
                            }
                        } else if (command == "sqrt") {
                            val degreeText = degree?.let { formatLatexToUnicode(it, depth + 1) }
                            val root = if (degreeText == null) "√" else degreeText.mapNotNull { superscripts[it] }.joinToString("").ifBlank { "($degreeText)" } + "√"
                            out.append(root).append(if (first.first.any { it in "+- " }) "($a)" else a)
                            i = first.second; continue
                        } else {
                            out.append(if (command == "mathbb") blackboard[a] ?: a else a)
                            i = first.second; continue
                        }
                    }
                }
                out.append(symbols[command] ?: "\\" + command)
                i = end
            } else { out.append(source[i]); i++ }
        }
        return out.toString()
    }

    private fun readBrace(source: String, from: Int): Pair<String, Int>? {
        var start = from
        while (start < source.length && source[start].isWhitespace()) start++
        if (start >= source.length || source[start] != '{') return null
        var depth = 1
        var i = start + 1
        while (i < source.length) {
            if (source[i] == '{' && !isEscaped(source, i)) depth++
            if (source[i] == '}' && !isEscaped(source, i)) {
                depth--
                if (depth == 0) return source.substring(start + 1, i) to i + 1
            }
            i++
        }
        return null
    }
    private fun wrapFractionPart(value: String): String = if (value.any { it in "+- ×÷/ " }) "($value)" else value

    private fun convertScripts(source: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < source.length) {
            val marker = source[i]
            if (marker == '^' || marker == '_') {
                var end = i + 1
                val value: String
                if (end < source.length && source[end] == '{') {
                    val brace = readBrace(source, end)
                    if (brace == null) { out.append(marker); i++; continue }
                    value = brace.first; end = brace.second
                } else if (end < source.length) { value = source[end].toString(); end++ }
                else { out.append(marker); i++; continue }
                val map = if (marker == '^') superscripts else subscripts
                val converted = value.mapNotNull { map[it] }
                if (value.isNotEmpty() && converted.size == value.length) out.append(converted.joinToString(""))
                else out.append(marker).append('(').append(value).append(')')
                i = end
            } else { out.append(source[i]); i++ }
        }
        return out.toString()
    }
}
