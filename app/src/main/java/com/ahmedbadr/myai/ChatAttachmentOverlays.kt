package com.ahmedbadr.myai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ahmedbadr.myai.gemini.DocumentAttachmentCategory
import com.ahmedbadr.myai.gemini.GeminiDocumentAttachmentStore
import com.ahmedbadr.myai.gemini.GeminiImageAttachmentStore
import com.ahmedbadr.myai.gemini.StoredGeminiDocument
import com.ahmedbadr.myai.gemini.StoredGeminiImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.max

@Composable
internal fun ImageAttachmentLightboxDialog(
    image: StoredGeminiImage,
    imageStore: GeminiImageAttachmentStore,
    onDismiss: () -> Unit
) {
    val decodedResult by produceState<Result<Bitmap>?>(initialValue = null, image, imageStore) {
        value = withContext(Dispatchers.IO) {
            var bytes: ByteArray? = null
            try {
                bytes = imageStore.read(image)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Invalid image dimensions" }

                // Request half of the desired maximum so the helper's power-of-two
                // sampling never leaves the decoded longest edge above 2048 px.
                val longestEdge = max(bounds.outWidth, bounds.outHeight).toLong()
                val targetWidth = (bounds.outWidth.toLong() * 1024L / longestEdge).toInt().coerceAtLeast(1)
                val targetHeight = (bounds.outHeight.toLong() * 1024L / longestEdge).toInt().coerceAtLeast(1)
                val options = BitmapFactory.Options().apply {
                    inSampleSize = calculateThumbnailInSampleSize(
                        bounds.outWidth,
                        bounds.outHeight,
                        targetWidth,
                        targetHeight
                    )
                }
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                    ?: throw IllegalStateException("Unable to decode image")
                Result.success(bitmap)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Result.failure(error)
            } finally {
                bytes?.fill(0)
            }
        }
    }

    var scale by remember(image) { mutableStateOf(1f) }
    var offset by remember(image) { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier.fillMaxSize().background(Color(0xF5000000))
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .background(Color(0xE6101828))
                        .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            image.displayName,
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            formatBytes(image.sizeBytes),
                            color = Color.White.copy(alpha = 0.65f),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    if (scale > 1.05f) {
                        TextButton(onClick = {
                            scale = 1f
                            offset = Offset.Zero
                        }) {
                            Text("Reset", color = Color.White.copy(alpha = 0.85f))
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close image preview", tint = Color.White)
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        decodedResult == null -> CircularProgressIndicator(color = Color.White)
                        decodedResult?.isSuccess == true -> {
                            val bitmap = decodedResult!!.getOrThrow()
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = image.displayName,
                                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                                    .pointerInput(bitmap) {
                                        detectTransformGestures { _, pan, zoom, _ ->
                                            val nextScale = (scale * zoom).coerceIn(1f, 4f)
                                            scale = nextScale
                                            offset = if (nextScale <= 1.02f) Offset.Zero else offset + pan
                                        }
                                    }
                                    .pointerInput(bitmap) {
                                        detectTapGestures(onDoubleTap = {
                                            scale = if (scale > 1.05f) 1f else 2.5f
                                            offset = Offset.Zero
                                        })
                                    }
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                        translationX = offset.x
                                        translationY = offset.y
                                    }
                            )
                        }
                        else -> Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Rounded.BrokenImage,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.7f),
                                modifier = Modifier.size(42.dp)
                            )
                            Text("Unable to load image", color = Color.White.copy(alpha = 0.85f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DocumentAttachmentPreviewDialog(
    document: StoredGeminiDocument,
    documentStore: GeminiDocumentAttachmentStore,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val textResult by produceState<Result<String>?>(initialValue = null, document, documentStore) {
        value = if (document.category == DocumentAttachmentCategory.TEXT) {
            withContext(Dispatchers.IO) {
                try {
                    Result.success(documentStore.readTextContent(document))
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Result.failure(error)
                }
            }
        } else {
            null
        }
    }
    var copied by remember(document) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.82f),
            shape = RoundedCornerShape(18.dp),
            color = Color(0xFF080D16),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 9.dp, bottom = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            document.category.badgeLabel,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            document.displayName,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            formatBytes(document.sizeBytes),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    if (document.category == DocumentAttachmentCategory.TEXT && textResult?.isSuccess == true) {
                        TextButton(onClick = {
                            clipboard.setText(AnnotatedString(textResult?.getOrNull().orEmpty()))
                            copied = true
                        }) {
                            Icon(
                                if (copied) Icons.Rounded.Check else Icons.Rounded.Description,
                                contentDescription = null,
                                tint = if (copied) Color(0xFF34D399) else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                if (copied) "Copied" else "Copy",
                                color = if (copied) Color(0xFF34D399) else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close document preview")
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (document.category == DocumentAttachmentCategory.TEXT) {
                        when {
                            textResult == null -> CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            textResult?.isFailure == true -> Text(
                                textResult?.exceptionOrNull()?.localizedMessage
                                    ?.takeIf { it.isNotBlank() } ?: "Unable to load document text.",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            else -> {
                                val content = textResult?.getOrNull().orEmpty()
                                val extension = document.displayName.substringAfterLast('.', "").lowercase()
                                val isCode = extension in CODE_FILE_EXTENSIONS
                                val direction = if (isCode) TextDirection.Ltr
                                    else if (isRtlDominantText(content)) TextDirection.Rtl else TextDirection.Ltr
                                SelectionContainer {
                                    Text(
                                        text = content,
                                        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontFamily = if (isCode) FontFamily.Monospace else FontFamily.Default,
                                        style = (if (isCode) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium)
                                            .copy(textDirection = direction, lineHeight = 21.sp)
                                    )
                                }
                            }
                        }
                    } else {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF101B2B),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(11.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(38.dp)
                                )
                                Text(
                                    document.displayName,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    document.mimeType,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    formatBytes(document.sizeBytes),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Text(
                                    "Inline text preview is currently available for text and code attachments. This ${document.category.badgeLabel} file is attached for Gemini analysis.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private val CODE_FILE_EXTENSIONS = setOf(
    "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "json", "xml",
    "html", "css", "sql", "sh", "gradle", "yaml", "yml", "c", "cpp", "go", "rs"
)
