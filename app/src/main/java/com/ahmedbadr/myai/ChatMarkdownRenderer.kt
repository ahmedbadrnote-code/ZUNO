package com.ahmedbadr.myai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.delay


@Composable
private fun MarkdownDisplayMath(formula: String, isClosed: Boolean, highlightQuery: String) {
    val highlighted = remember(formula, highlightQuery) {
        buildAnnotatedString {
            append(formula)
            val query = highlightQuery.trim()
            if (query.isNotEmpty()) {
                var from = 0
                while (from <= formula.length - query.length) {
                    val start = formula.indexOf(query, from, ignoreCase = true)
                    if (start < 0) break
                    addStyle(SpanStyle(background = Color(0x662F9BFF), color = Color.White, fontWeight = FontWeight.SemiBold), start, start + query.length)
                    from = start + query.length
                }
            }
        }
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = Color(0xFF080D16),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        ) {
            Text(
                text = highlighted,
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 13.dp),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                color = Color(0xFFEAF3FF)
            )
        }
    }
}

@Composable
internal fun MarkdownMessage(
    markdown: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    secondaryTextColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    highlightQuery: String = "",
    onOpenUrl: ((String) -> Unit)? = null
) {
    val blocks = remember(markdown) { ChatMarkdownParser.parse(markdown) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Paragraph -> {
                    val isRtl = remember(block.text) { isRtlDominantText(block.text) }
                    CompositionLocalProvider(LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                        Text(
                            text = rememberInlineMarkdown(block.text, highlightQuery, onOpenUrl),
                            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp, textDirection = if (isRtl) TextDirection.Rtl else TextDirection.Ltr),
                            color = textColor
                        )
                    }
                }
                is MarkdownBlock.Heading -> {
                    val isRtl = remember(block.text) { isRtlDominantText(block.text) }
                    val headingStyle = when (block.level) {
                        1 -> MaterialTheme.typography.headlineSmall
                        2 -> MaterialTheme.typography.titleLarge
                        3 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleSmall
                    }
                    CompositionLocalProvider(LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                        Text(
                            text = rememberInlineMarkdown(block.text, highlightQuery, onOpenUrl),
                            style = headingStyle.copy(fontWeight = FontWeight.SemiBold, textDirection = if (isRtl) TextDirection.Rtl else TextDirection.Ltr),
                            color = textColor
                        )
                    }
                }
                is MarkdownBlock.Code -> MarkdownCodeBlock(block.language, block.text, block.isClosed)
                is MarkdownBlock.Math -> MarkdownDisplayMath(block.formatted, block.isClosed, highlightQuery)
                is MarkdownBlock.BulletList -> Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    block.structuredItems.forEach { item ->
                        val isRtl = remember(item.text) { isRtlDominantText(item.text) }
                        CompositionLocalProvider(LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(start = (item.indentLevel * 14).dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = item.markerNumber?.let { "$it." } ?: if (item.indentLevel == 0) "•" else "◦",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = rememberInlineMarkdown(item.text, highlightQuery, onOpenUrl),
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 23.sp, textDirection = if (isRtl) TextDirection.Rtl else TextDirection.Ltr),
                                    color = textColor
                                )
                            }
                        }
                    }
                }
                is MarkdownBlock.Quote -> MarkdownQuoteBlock(
                    text = block.text,
                    textColor = secondaryTextColor,
                    highlightQuery = highlightQuery,
                    onOpenUrl = onOpenUrl
                )
                is MarkdownBlock.Table -> MarkdownTable(
                    headers = block.headers,
                    rows = block.rows,
                    textColor = textColor,
                    highlightQuery = highlightQuery,
                    onOpenUrl = onOpenUrl
                )
                MarkdownBlock.Divider -> HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            }
        }
    }
}

@Composable
private fun MarkdownQuoteBlock(
    text: String,
    textColor: Color,
    highlightQuery: String,
    onOpenUrl: ((String) -> Unit)?
) {
    val isRtl = remember(text) { isRtlDominantText(text) }
    val primaryColor = MaterialTheme.colorScheme.primary
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().drawBehind {
                val barWidth = 3.5.dp.toPx()
                val radius = 2.dp.toPx()
                drawRoundRect(
                    color = primaryColor,
                    topLeft = androidx.compose.ui.geometry.Offset(if (isRtl) size.width - barWidth else 0f, 0f),
                    size = androidx.compose.ui.geometry.Size(barWidth, size.height),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius)
                )
            }.padding(
                start = if (isRtl) 12.dp else 15.dp,
                end = if (isRtl) 15.dp else 12.dp,
                top = 8.dp,
                bottom = 8.dp
            )
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                Text(
                    text = rememberInlineMarkdown(text, highlightQuery, onOpenUrl),
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp, textDirection = if (isRtl) TextDirection.Rtl else TextDirection.Ltr),
                    color = textColor
                )
            }
        }
    }
}

@Composable
private fun MarkdownCodeBlock(language: String, code: String, isClosed: Boolean) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(code) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }
    val highlightedCode = remember(code, language) { buildHighlightedCode(code, language) }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFF060B14),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
        ) {
            Column {
                DisableSelection {
                    Surface(color = Color(0xFF0E1828), modifier = Modifier.fillMaxWidth()) {
                        Column {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 11.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    language.ifBlank { "Code" },
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (!isClosed) {
                                    Text(
                                        "Streaming…",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.clickable {
                                    clipboard.setText(AnnotatedString(code))
                                    copied = true
                                }.padding(horizontal = 3.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (copied) Icons.Rounded.Check else Icons.Filled.ContentCopy,
                                    contentDescription = null,
                                    tint = if (copied) Color(0xFF34D399) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    if (copied) "Copied" else "Copy",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (copied) Color(0xFF34D399) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        }
                    }
                }
                Text(
                    text = highlightedCode,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp, textDirection = TextDirection.Ltr),
                    softWrap = false,
                    color = Color(0xFFE6F0FF),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        }
    }
}

private fun buildHighlightedCode(code: String, language: String): AnnotatedString {
    val rawTokens = ChatCodeHighlighter.tokenize(code, language)
    val isolated = ChatCodeHighlighter.isolateRtlRunsForLtrDisplay(code, rawTokens)
    return buildAnnotatedString {
        append(isolated.text)
        isolated.tokens.forEach { token ->
            val style = when (token.type) {
                CodeTokenType.KEYWORD -> SpanStyle(color = Color(0xFF63B3FF), fontWeight = FontWeight.Medium)
                CodeTokenType.STRING -> SpanStyle(color = Color(0xFF6EE7B7))
                CodeTokenType.COMMENT -> SpanStyle(color = Color(0xFF7B93AD), fontStyle = FontStyle.Italic)
                CodeTokenType.NUMBER -> SpanStyle(color = Color(0xFFFBBF24))
                CodeTokenType.TYPE_OR_ANNOTATION -> SpanStyle(color = Color(0xFFC4B5FD))
            }
            addStyle(style, token.start, token.end)
        }
    }
}

@Composable
private fun MarkdownTable(
    headers: List<String>,
    rows: List<List<String>>,
    textColor: Color,
    highlightQuery: String,
    onOpenUrl: ((String) -> Unit)?
) {
    val columnWidths = remember(headers, rows) {
        headers.indices.map { colIndex ->
            val maxChars = (listOf(headers[colIndex]) + rows.map { it.getOrElse(colIndex) { "" } })
                .maxOfOrNull { it.length } ?: 0
            (maxChars * 7 + 28).coerceIn(104, 200).dp
        }
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF060B14),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
    ) {
        Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            Row(
                modifier = Modifier.height(IntrinsicSize.Min).background(Color(0xFF101B2B)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                headers.forEachIndexed { colIndex, cellText ->
                    MarkdownTableCell(
                        cellText = cellText,
                        width = columnWidths[colIndex],
                        textColor = textColor,
                        highlightQuery = highlightQuery,
                        onOpenUrl = onOpenUrl,
                        header = true
                    )
                    if (colIndex != headers.lastIndex) VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            rows.forEachIndexed { rowIndex, row ->
                Row(
                    modifier = Modifier.height(IntrinsicSize.Min).background(
                        if (rowIndex % 2 == 0) Color(0xFF080D16) else Color(0xFF0C1422)
                    ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    headers.indices.forEach { colIndex ->
                        MarkdownTableCell(
                            cellText = row.getOrElse(colIndex) { "" },
                            width = columnWidths[colIndex],
                            textColor = textColor,
                            highlightQuery = highlightQuery,
                            onOpenUrl = onOpenUrl,
                            header = false
                        )
                        if (colIndex != headers.lastIndex) VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                }
                if (rowIndex != rows.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
    }
}

@Composable
private fun MarkdownTableCell(
    cellText: String,
    width: androidx.compose.ui.unit.Dp,
    textColor: Color,
    highlightQuery: String,
    onOpenUrl: ((String) -> Unit)?,
    header: Boolean
) {
    val cellRtl = remember(cellText) { isRtlDominantText(cellText) }
    Box(modifier = Modifier.width(width).fillMaxHeight().padding(horizontal = 10.dp, vertical = 8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides if (cellRtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
            Text(
                text = rememberInlineMarkdown(cellText, highlightQuery, onOpenUrl),
                style = (if (header) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodySmall)
                    .copy(fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal, textDirection = if (cellRtl) TextDirection.Rtl else TextDirection.Ltr),
                color = textColor
            )
        }
    }
}

@Composable
private fun rememberInlineMarkdown(
    source: String,
    highlightQuery: String,
    onOpenUrl: ((String) -> Unit)?
): AnnotatedString {
    val linkColor = MaterialTheme.colorScheme.primary
    val parsedNodes = remember(source) { parseInlineMarkdown(source) }
    return remember(source, highlightQuery, onOpenUrl, linkColor, parsedNodes) {
        buildAnnotatedString {
            fun appendNodes(nodes: List<InlineMarkdownNode>) {
                nodes.forEach { node ->
                    when (node) {
                        is InlineMarkdownNode.Text -> append(node.text)
                        is InlineMarkdownNode.Math -> withStyle(SpanStyle(color = Color(0xFFEAF3FF), fontWeight = FontWeight.Medium)) { append(node.displayText) }
                        is InlineMarkdownNode.Code -> withStyle(
                            SpanStyle(fontFamily = FontFamily.Monospace, background = Color(0xFF15243A), color = Color(0xFF75C8FF))
                        ) { append(node.text) }
                        is InlineMarkdownNode.Link -> withLink(
                            LinkAnnotation.Url(
                                url = node.url,
                                styles = TextLinkStyles(style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
                                linkInteractionListener = onOpenUrl?.let { open ->
                                    LinkInteractionListener { open(node.url) }
                                }
                            )
                        ) { append(node.label) }
                        is InlineMarkdownNode.Styled -> {
                            val style = when (node.style) {
                                InlineMarkdownStyle.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
                                InlineMarkdownStyle.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                                InlineMarkdownStyle.BOLD_ITALIC -> SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)
                                InlineMarkdownStyle.STRIKETHROUGH -> SpanStyle(textDecoration = TextDecoration.LineThrough)
                            }
                            withStyle(style) { appendNodes(node.children) }
                        }
                    }
                }
            }
            appendNodes(parsedNodes)
            val query = highlightQuery.trim()
            if (query.isNotEmpty()) {
                val content = toAnnotatedString().text
                var searchFrom = 0
                while (searchFrom <= content.length - query.length) {
                    val start = content.indexOf(query, searchFrom, ignoreCase = true)
                    if (start < 0) break
                    addStyle(
                        SpanStyle(background = Color(0x662F9BFF), color = Color(0xFFFFFFFF), fontWeight = FontWeight.SemiBold),
                        start,
                        start + query.length
                    )
                    searchFrom = start + query.length
                }
            }
        }
    }
}
