package com.ahmedbadr.myai

internal enum class CodeTokenType { KEYWORD, STRING, COMMENT, NUMBER, TYPE_OR_ANNOTATION }

internal data class CodeTokenSpan(val start: Int, val end: Int, val type: CodeTokenType)

internal data class IsolatedCodeDisplay(val text: String, val tokens: List<CodeTokenSpan>)

internal object ChatCodeHighlighter {
    const val MAX_HIGHLIGHT_LENGTH = 24_000

    fun isolateRtlRunsForLtrDisplay(
        code: String,
        tokens: List<CodeTokenSpan>
    ): IsolatedCodeDisplay {
        fun isStrongRtl(codePoint: Int): Boolean =
            Character.getDirectionality(codePoint) == Character.DIRECTIONALITY_RIGHT_TO_LEFT ||
                Character.getDirectionality(codePoint) == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC

        var scan = 0
        var hasRtl = false
        while (scan < code.length) {
            val cp = code.codePointAt(scan)
            if (isStrongRtl(cp)) {
                hasRtl = true
                break
            }
            scan += Character.charCount(cp)
        }
        if (code.isEmpty() || !hasRtl) return IsolatedCodeDisplay(code, tokens)

        val sb = StringBuilder(code.length + 16)
        val indexMap = IntArray(code.length + 1)
        fun isCombiningMark(cp: Int) = Character.getType(cp) == Character.NON_SPACING_MARK.toInt()
        fun isRunSeparator(c: Char) = c == ' ' || c == '_'
        fun canContinueRun(cp: Int) = isStrongRtl(cp) || isCombiningMark(cp)

        var offset = 0
        while (offset < code.length) {
            val cp = code.codePointAt(offset)
            val charCount = Character.charCount(cp)
            if (!isStrongRtl(cp)) {
                for (i in 0 until charCount) indexMap[offset + i] = sb.length + i
                sb.append(code, offset, offset + charCount)
                offset += charCount
                indexMap[offset] = sb.length
                continue
            }

            val runStart = offset
            var runEnd = offset + charCount
            while (runEnd < code.length) {
                val next = code.codePointAt(runEnd)
                if (next == '\n'.code || next == '\r'.code) break
                if (canContinueRun(next)) {
                    runEnd += Character.charCount(next)
                    continue
                }
                if (next <= Char.MAX_VALUE.code && isRunSeparator(next.toChar())) {
                    var lookAhead = runEnd
                    while (lookAhead < code.length && isRunSeparator(code[lookAhead])) lookAhead++
                    if (lookAhead < code.length && isStrongRtl(code.codePointAt(lookAhead))) {
                        runEnd = lookAhead
                        continue
                    }
                }
                break
            }

            sb.append('\u2067')
            for (i in runStart until runEnd) {
                indexMap[i] = sb.length + (i - runStart)
            }
            sb.append(code, runStart, runEnd)
            indexMap[runEnd] = sb.length
            sb.append('\u2069')
            offset = runEnd
        }
        indexMap[code.length] = sb.length
        val remapped = tokens.map { token ->
            CodeTokenSpan(indexMap[token.start], indexMap[token.end], token.type)
        }
        return IsolatedCodeDisplay(sb.toString(), remapped)
    }

    private enum class Profile {
        KOTLIN_JAVA, PYTHON, JS_TS, JSON, SQL, BASH, XML_HTML, GENERIC
    }

    private val keywords = mapOf(
        Profile.KOTLIN_JAVA to setOf("abstract", "as", "assert", "break", "case", "catch", "class", "const", "continue", "default", "do", "else", "enum", "extends", "final", "finally", "for", "fun", "if", "implements", "import", "in", "instanceof", "interface", "internal", "is", " native", "new", "object", "open", "override", "package", "private", "protected", "public", "return", "static", "super", "switch", "this", "throw", "throws", "try", "typealias", "val", "var", "void", "volatile", "when", "while", "synchronized", "lateinit", "data", "sealed", "suspend", "inline", "noinline", "crossinline", "reified", "where", "true", "false", "null"),
        Profile.PYTHON to setOf("and", "as", "assert", "async", "await", "break", "class", "continue", "def", "del", "elif", "else", "except", "finally", "for", "from", "global", "if", "import", "in", "is", "lambda", "nonlocal", "not", "or", "pass", "raise", "return", "try", "while", "with", "yield", "None", "True", "False"),
        Profile.JS_TS to setOf("async", "await", "break", "case", "catch", "class", "const", "continue", "debugger", "default", "delete", "do", "else", "export", "extends", "false", "finally", "for", "from", "function", "if", "import", "in", "instanceof", "let", "new", "null", "of", "return", "static", "super", "switch", "this", "throw", "true", "try", "typeof", "var", "void", "while", "with", "yield", "interface", "type", "implements", "enum", "declare", "namespace", "keyof", "readonly", "as", "satisfies"),
        Profile.JSON to setOf("true", "false", "null"),
        Profile.SQL to setOf("add", "all", "alter", "and", "as", "asc", "begin", "between", "by", "case", "check", "column", "commit", "constraint", "create", "cross", "database", "default", "delete", "desc", "distinct", "drop", "else", "end", "exists", "foreign", "from", "full", "group", "having", "in", "index", "inner", "insert", "into", "is", "join", "key", "left", "like", "limit", "not", "null", "offset", "on", "or", "order", "outer", "primary", "references", "right", "rollback", "select", "set", "table", "then", " union", "unique", "update", " values", "when", "where", "with"),
        Profile.BASH to setOf("case", "do", "done", "elif", "else", "esac", "fi", "for", "function", "if", "in", "select", "then", "time", "until", "while")
    )

    fun tokenize(code: String, language: String): List<CodeTokenSpan> {
        if (code.isEmpty() || code.length > MAX_HIGHLIGHT_LENGTH) return emptyList()
        val profile = when (language.trim().lowercase()) {
            "kt", "kotlin", "java" -> Profile.KOTLIN_JAVA
            "py", "python" -> Profile.PYTHON
            "js", "javascript", "ts", "typescript", "jsx", "tsx" -> Profile.JS_TS
            "json", "jsonc" -> Profile.JSON
            "sql", "sqlite", "postgres", "postgresql", "mysql" -> Profile.SQL
            "sh", "bash", "shell", "zsh" -> Profile.BASH
            "xml", "html", "htm", "svg" -> Profile.XML_HTML
            "c", "cpp", "c++", "cs", "csharp", "go", "rust", "rs", "dart", "swift" -> Profile.GENERIC
            else -> Profile.GENERIC
        }
        val result = ArrayList<CodeTokenSpan>()
        val n = code.length
        var i = 0

        fun emit(start: Int, end: Int, type: CodeTokenType) {
            if (start < end) result += CodeTokenSpan(start, end, type)
        }
        fun idStart(c: Char) = c.isLetter() || c == '_' || c == '$'
        fun idPart(c: Char) = c.isLetterOrDigit() || c == '_' || c == '$'
        fun lineComment(at: Int): Boolean = when (profile) {
            Profile.PYTHON, Profile.BASH -> code[at] == '#'
            Profile.SQL -> code.startsWith("--", at)
            Profile.XML_HTML -> code.startsWith("<!--", at)
            else -> code.startsWith("//", at)
        }
        fun blockComment(at: Int) = when (profile) {
            Profile.XML_HTML -> code.startsWith("<!--", at)
            Profile.SQL, Profile.KOTLIN_JAVA, Profile.JS_TS, Profile.JSON, Profile.GENERIC -> code.startsWith("/*", at)
            else -> false
        }

        while (i < n) {
            val start = i
            if (lineComment(i)) {
                val xml = profile == Profile.XML_HTML && code.startsWith("<!--", i)
                i = if (xml) {
                    val close = code.indexOf("-->", i + 4)
                    if (close < 0) n else close + 3
                } else {
                    val end = code.indexOf('\n', i)
                    if (end < 0) n else end
                }
                emit(start, i, CodeTokenType.COMMENT)
                continue
            }
            if (blockComment(i)) {
                val closeToken = if (profile == Profile.XML_HTML) "-->" else "*/"
                val openLength = if (profile == Profile.XML_HTML) 4 else 2
                val close = code.indexOf(closeToken, i + openLength)
                i = if (close < 0) n else close + closeToken.length
                emit(start, i, CodeTokenType.COMMENT)
                continue
            }

            val triple = (profile == Profile.KOTLIN_JAVA || profile == Profile.PYTHON) &&
                (code.startsWith("\"\"\"", i) || (profile == Profile.PYTHON && code.startsWith("'''", i)))
            val quote = code[i]
            val isString = triple || quote == '"' || quote == '\'' ||
                ((profile == Profile.JS_TS || profile == Profile.BASH) && quote == '`')
            if (isString) {
                val delimiter = if (triple) code.substring(i, i + 3) else quote.toString()
                i += delimiter.length
                while (i < n) {
                    if (code[i] == '\\') {
                        i = (i + 2).coerceAtMost(n)
                    } else if (code.startsWith(delimiter, i)) {
                        i += delimiter.length
                        break
                    } else {
                        i++
                    }
                }
                emit(start, i, CodeTokenType.STRING)
                continue
            }

            if (profile == Profile.XML_HTML && quote == '<' && i + 1 < n &&
                (idStart(code[i + 1]) || code[i + 1] == '/')) {
                i++
                if (i < n && code[i] == '/') i++
                val nameStart = i
                while (i < n && (idPart(code[i]) || code[i] == ':' || code[i] == '-' || code[i] == '.')) i++
                emit(nameStart, i, CodeTokenType.KEYWORD)
                while (i < n && code[i] != '>') {
                    if (code[i].isWhitespace() || code[i] == '/') { i++; continue }
                    if (idStart(code[i])) {
                        val attrStart = i++
                        while (i < n && (idPart(code[i]) || code[i] == ':' || code[i] == '-' || code[i] == '.')) i++
                        emit(attrStart, i, CodeTokenType.TYPE_OR_ANNOTATION)
                        while (i < n && code[i].isWhitespace()) i++
                        if (i < n && code[i] == '=') {
                            i++
                            while (i < n && code[i].isWhitespace()) i++
                            if (i < n && (code[i] == '"' || code[i] == '\'')) {
                                val q = code[i++]
                                val valueStart = i - 1
                                while (i < n && code[i] != q) {
                                    if (code[i] == '\\' && i + 1 < n) i += 2 else i++
                                }
                                if (i < n) i++
                                emit(valueStart, i, CodeTokenType.STRING)
                            }
                        }
                    } else i++
                }
                if (i < n) i++
                continue
            }

            if (code[i] == '@' && profile in setOf(Profile.KOTLIN_JAVA, Profile.PYTHON, Profile.JS_TS, Profile.GENERIC) &&
                i + 1 < n && idStart(code[i + 1])) {
                i += 2
                while (i < n && idPart(code[i])) i++
                emit(start, i, CodeTokenType.TYPE_OR_ANNOTATION)
                continue
            }

            val previousIsIdentifier = i > 0 && idPart(code[i - 1])
            if (!previousIsIdentifier && code[i].isDigit()) {
                if (code.startsWith("0x", i, true)) {
                    i += 2
                    val digits = i
                    while (i < n && (code[i].digitToIntOrNull(16) != null || code[i] == '_')) i++
                    if (i == digits) i = start + 1
                } else {
                    while (i < n && (code[i].isDigit() || code[i] == '_')) i++
                    if (i < n && code[i] == '.' && i + 1 < n && code[i + 1].isDigit()) {
                        i++
                        while (i < n && (code[i].isDigit() || code[i] == '_')) i++
                    }
                    if (i < n && code[i] in "lLfFuU") i++
                }
                emit(start, i, CodeTokenType.NUMBER)
                continue
            }

            if (idStart(code[i])) {
                i++
                while (i < n && idPart(code[i])) i++
                val word = code.substring(start, i)
                val keywordSet = keywords[profile]
                val keyword = if (profile == Profile.SQL) keywordSet?.any { it.equals(word, true) } == true
                    else keywordSet?.contains(word) == true
                if (keyword) emit(start, i, CodeTokenType.KEYWORD)
                else if (profile !in setOf(Profile.JSON, Profile.BASH, Profile.SQL) &&
                    word.firstOrNull()?.isUpperCase() == true && word.any { it.isLowerCase() }) {
                    emit(start, i, CodeTokenType.TYPE_OR_ANNOTATION)
                }
                continue
            }
            i++
        }
        return result
    }
}
