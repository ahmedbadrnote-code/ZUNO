package com.ahmedbadr.myai.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import com.ahmedbadr.myai.zunoSwitchColors
import com.ahmedbadr.myai.ZunoSectionHeader
import com.ahmedbadr.myai.ZunoSettingsCard
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ahmedbadr.myai.ui.components.ZunoPrimaryButton
import com.ahmedbadr.myai.ui.components.ZunoSecondaryButton
import com.ahmedbadr.myai.ZunoAlertDialog
import com.ahmedbadr.myai.ZunoDialogCancelButton
import com.ahmedbadr.myai.ZunoDialogDestructiveButton
import com.ahmedbadr.myai.ZunoDialogPrimaryButton
import com.ahmedbadr.myai.zunoOutlinedTextFieldColors
import com.ahmedbadr.myai.data.local.entity.MemoryEntity

@Composable
fun MemoryManagerPanel(
    memories: List<MemoryEntity>,
    memoryEnabled: Boolean,
    onMemoryEnabledChange: (Boolean) -> Unit,
    suggestionsEnabled: Boolean,
    onSuggestionsEnabledChange: (Boolean) -> Unit,
    onAdd: (String, String) -> Unit,
    onUpdate: (String, String, String) -> Unit,
    onDelete: (String) -> Unit,
    onAccept: (String) -> Unit,
    onReject: (String) -> Unit,
    onClearAll: () -> Unit,
    memoryStatus: String? = null
) {
    var editing by remember { mutableStateOf<MemoryEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }

    com.ahmedbadr.myai.ZunoSettingsCard {
        ZunoSectionHeader(icon = Icons.Rounded.Psychology, title = "Memory", subtitle = "Stored locally on this device")
        Text("Saved information stays on this device. When Memory is off, no memories are added to Gemini requests.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Enable Memory", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = memoryEnabled, onCheckedChange = onMemoryEnabledChange, colors = zunoSwitchColors())
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Suggest memories", style = MaterialTheme.typography.bodyMedium)
                Text("ZUNO may suggest stable facts after a completed reply. Nothing is saved without your approval.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = suggestionsEnabled, enabled = memoryEnabled, onCheckedChange = onSuggestionsEnabledChange, colors = zunoSwitchColors())
        }
        memoryStatus?.takeIf { it.isNotBlank() }?.let { status ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Text(
                    status,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (!memoryEnabled) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.PauseCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Memory is paused — enable Memory to add or apply memories.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (memoryEnabled) {
                ZunoPrimaryButton(
                    text = "Add memory",
                    icon = Icons.Rounded.Add,
                    onClick = { title = ""; content = ""; adding = true },
                    modifier = Modifier.weight(1f)
                )
            } else {
                ZunoSecondaryButton(
                    onClick = {},
                    enabled = false,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add memory")
                }
            }
            OutlinedButton(
                onClick = { confirmClear = true },
                enabled = memories.isNotEmpty(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f),
                border = BorderStroke(1.dp, if (memories.isNotEmpty()) MaterialTheme.colorScheme.error.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error, disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
            ) { Text("Clear all") }
        }
        val pending = memories.filter { it.status == "pending" }
        val saved = memories.filter { it.status == "active" }
        if (pending.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Text("Suggestions awaiting approval", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            pending.forEach { memory ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(memory.title, style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content))
                        Text(memory.content, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
                        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Text(memory.category, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onAccept(memory.id) }, enabled = memoryEnabled, shape = RoundedCornerShape(12.dp)) {
                                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Save")
                            }
                            TextButton(onClick = { onReject(memory.id) }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)) {
                                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Dismiss")
                            }
                        }
                    }
                }
            }
        }
        Text("Saved memories (${saved.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        if (saved.isEmpty()) Text("No saved memories yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        saved.forEach { memory ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(memory.title, style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content))
                    Text(memory.content, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
                    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Text(memory.category, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { title = memory.title; content = memory.content; editing = memory }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary)) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Edit")
                        }
                        TextButton(onClick = { onDelete(memory.id) }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Delete")
                        }
                    }
                }
            }
        }
    }

    if (adding || editing != null) {
        MemoryEditorDialog(
            adding = adding,
            title = title,
            content = content,
            onTitleChange = { title = it.take(80) },
            onContentChange = { content = it.take(1000) },
            onDismiss = { adding = false; editing = null },
            onSave = {
                val current = editing
                if (current == null) onAdd(title.trim(), content.trim())
                else onUpdate(current.id, title.trim(), content.trim())
                adding = false
                editing = null
            }
        )
    }
    if (confirmClear) {
        ZunoAlertDialog(
            onDismissRequest = { confirmClear = false },
            title = "Delete all memories?",
            icon = Icons.Rounded.DeleteOutline,
            isDestructive = true,
            text = { Text("This permanently deletes saved memories and pending suggestions from this device. Chat history is not affected.") },
            confirmButton = { ZunoDialogDestructiveButton("Delete all", onClick = { onClearAll(); confirmClear = false }) },
            dismissButton = { ZunoDialogCancelButton(onClick = { confirmClear = false }) }
        )
    }
}


@Composable
private fun MemoryEditorDialog(
    adding: Boolean,
    title: String,
    content: String,
    onTitleChange: (String) -> Unit,
    onContentChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    ZunoAlertDialog(
        onDismissRequest = onDismiss,
        title = if (adding) "Add memory" else "Edit memory",
        icon = Icons.Rounded.EditNote,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = onTitleChange,
                    label = { Text("Title") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = zunoOutlinedTextFieldColors()
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = onContentChange,
                    label = { Text("Information") },
                    minLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    colors = zunoOutlinedTextFieldColors()
                )
            }
        },
        confirmButton = {
            ZunoDialogPrimaryButton(
                "Save",
                enabled = title.isNotBlank() && content.isNotBlank(),
                onClick = onSave
            )
        },
        dismissButton = { ZunoDialogCancelButton(onClick = onDismiss) }
    )
}
