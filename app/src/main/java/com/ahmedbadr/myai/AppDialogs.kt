package com.ahmedbadr.myai

import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.ahmedbadr.myai.ui.components.ZunoDestructiveButton
import com.ahmedbadr.myai.ui.components.ZunoPrimaryButton
import com.ahmedbadr.myai.ui.theme.MyAiTheme
import kotlinx.coroutines.delay
import com.ahmedbadr.myai.ui.theme.ZunoDesignTokens

@Composable
internal fun zunoOutlinedTextFieldColors(): TextFieldColors =
    OutlinedTextFieldDefaults.colors(
        focusedTextColor = MaterialTheme.colorScheme.onSurface,
        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
        cursorColor = MaterialTheme.colorScheme.primary,
        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        focusedLabelColor = MaterialTheme.colorScheme.primary,
        unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant
    )

@Composable
internal fun ZunoDialogPrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    ZunoPrimaryButton(text = text, onClick = onClick, enabled = enabled)
}

@Composable
internal fun ZunoDialogDestructiveButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    ZunoDestructiveButton(text = text, onClick = onClick, enabled = enabled)
}

@Composable
internal fun ZunoDialogCancelButton(text: String = "Cancel", enabled: Boolean = true, onClick: () -> Unit) {
    TextButton(
        enabled = enabled,
        onClick = onClick,
        colors = ButtonDefaults.textButtonColors(
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        )
    ) { Text(text) }
}

@Composable
internal fun ZunoAlertDialog(
    onDismissRequest: () -> Unit,
    title: String,
    icon: ImageVector? = null,
    isDestructive: Boolean = false,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    text: @Composable () -> Unit
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        MyAiTheme {
            val view = LocalView.current
            SideEffect {
                runCatching {
                    val window = (view.parent as? DialogWindowProvider)?.window
                    if (window != null) {
                        window.setDimAmount(0.78f)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                            window.attributes = window.attributes.apply { blurBehindRadius = 14 }
                        }
                    }
                }
            }
            Surface(
                modifier = Modifier.fillMaxWidth(0.86f).widthIn(max = 340.dp),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, ZunoDesignTokens.ElevatedMenuBorder),
                shadowElevation = 12.dp
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(22.dp),
                    horizontalAlignment = Alignment.Start
                ) {
                    if (icon != null) {
                        Surface(
                            modifier = Modifier.size(42.dp),
                            shape = CircleShape,
                            color = if (isDestructive) {
                                MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            }
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(10.dp))
                    CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                        text()
                    }
                    Spacer(Modifier.height(20.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        dismissButton?.invoke()
                        if (dismissButton != null) Spacer(Modifier.width(8.dp))
                        confirmButton()
                    }
                }
            }
        }
    }
}

/**
 * User's global choice for whether privacy disclosures should be shown.
 *
 * The choice changes only after the user confirms a disclosure with
 * "Don't show privacy notices again" checked. Dismissing a disclosure
 * never changes this preference.
 */
internal data class PrivacyNoticePreferenceState(
    val suppressNotices: Boolean = false
) {
    fun onContinue(dontShowAgain: Boolean): PrivacyNoticePreferenceState =
        if (dontShowAgain) copy(suppressNotices = true) else this

    fun restore(): PrivacyNoticePreferenceState = copy(suppressNotices = false)

    companion object {
        const val KEY = "suppress_privacy_notices"
    }
}

@Composable
internal fun PrivacyNoticeDialog(
    title: String,
    disclosure: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onContinue: () -> Unit,
    darkStyle: Boolean = false
) {
    ZunoAlertDialog(
        onDismissRequest = onDismiss,
        title = title,
        icon = Icons.Rounded.PrivacyTip,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(disclosure)
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(checked = checked, onCheckedChange = onCheckedChange)
                    Text("Don’t show privacy notices again")
                }
            }
        },
        confirmButton = { ZunoDialogPrimaryButton("Continue", onClick = onContinue) },
        dismissButton = { ZunoDialogCancelButton(onClick = onDismiss) }
    )
}

@Composable
internal fun RenameConversationDialog(
    value: String,
    onValueChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    var textFieldValue by remember {
        mutableStateOf(TextFieldValue(text = value, selection = TextRange(0, value.length)))
    }
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(value) {
        if (value != textFieldValue.text) {
            textFieldValue = TextFieldValue(value, selection = TextRange(value.length))
        }
    }
    LaunchedEffect(Unit) {
        delay(80)
        focusRequester.requestFocus()
        keyboardController?.show()
    }

    ZunoAlertDialog(
        onDismissRequest = onDismiss,
        title = "Rename conversation",
        icon = Icons.Rounded.Edit,
        text = {
            OutlinedTextField(
                value = textFieldValue,
                onValueChange = { updated ->
                    val clamped = if (updated.text.length <= 500) updated else updated.copy(
                        text = updated.text.take(500),
                        selection = TextRange(
                            minOf(updated.selection.start, 500),
                            minOf(updated.selection.end, 500)
                        )
                    )
                    textFieldValue = clamped
                    onValueChange(clamped.text)
                },
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                label = { Text("Conversation name") },
                trailingIcon = if (textFieldValue.text.isNotEmpty()) {
                    {
                        IconButton(onClick = {
                            textFieldValue = TextFieldValue("")
                            onValueChange("")
                        }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear name", modifier = Modifier.size(18.dp))
                        }
                    }
                } else null,
                colors = zunoOutlinedTextFieldColors()
            )
        },
        confirmButton = { ZunoDialogPrimaryButton("Save", enabled = value.isNotBlank(), onClick = onSave) },
        dismissButton = { ZunoDialogCancelButton(onClick = onDismiss) }
    )
}

@Composable
internal fun DeleteConversationDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    ZunoAlertDialog(
        onDismissRequest = onDismiss,
        title = "Delete conversation?",
        icon = Icons.Rounded.DeleteOutline,
        isDestructive = true,
        text = { Text("This conversation and all its messages will be permanently deleted from this device.") },
        confirmButton = { ZunoDialogDestructiveButton("Delete", onClick = onConfirm) },
        dismissButton = { ZunoDialogCancelButton(onClick = onDismiss) }
    )
}

@Composable
internal fun DeleteApiAccountDialog(
    accountLabel: String,
    projectLabel: String,
    errorMessage: String?,
    isDeleting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    ZunoAlertDialog(
        onDismissRequest = onDismiss,
        title = "Delete API account?",
        icon = Icons.Rounded.DeleteOutline,
        isDestructive = true,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Delete $accountLabel · $projectLabel? " +
                        "Its encrypted API key, pool health, and local usage history will be removed. " +
                        "Your conversations and messages will not be deleted."
                )
                errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            ZunoDialogDestructiveButton(
                if (isDeleting) "Deleting…" else "Delete account",
                enabled = !isDeleting,
                onClick = onConfirm
            )
        },
        dismissButton = { ZunoDialogCancelButton(enabled = !isDeleting, onClick = onDismiss) }
    )
}
