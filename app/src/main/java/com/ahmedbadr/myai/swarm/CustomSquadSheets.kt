package com.ahmedbadr.myai.swarm

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.ahmedbadr.myai.ui.components.ZunoPrimaryButton
import com.ahmedbadr.myai.ui.components.ZunoDestructiveButton
import androidx.compose.ui.unit.dp
import java.util.UUID
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CustomSquadsSheet(
    squads: List<CustomSquad>,
    selectedSquadId: String?,
    isCustomSquadRecipeActive: Boolean,
    onSelectSquad: (CustomSquad) -> Unit,
    onCreateNewSquad: () -> Unit,
    onEditSquad: (CustomSquad) -> Unit,
    onCloneSquad: (CustomSquad) -> Unit,
    onDeleteSquad: (CustomSquad) -> Unit,
    onDismiss: () -> Unit
) {
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    val userSquads = squads.filter { !it.isBuiltIn }
    val templates = squads.filter { it.isBuiltIn }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .navigationBarsPadding().imePadding().padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("My Squads", modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                ZunoPrimaryButton(text = "+ New Squad", onClick = onCreateNewSquad)
            }
            Text("Run a starter template or build your own multi-agent squad.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Text("Your Squads", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (userSquads.isEmpty()) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))) {
                    Text("Clone any template below or tap + New Squad to customize your own team.",
                        modifier = Modifier.fillMaxWidth().padding(13.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            userSquads.forEach { squad ->
                CustomSquadCard(squad, selectedSquadId, isCustomSquadRecipeActive,
                    pendingDeleteId == squad.id, { onSelectSquad(squad) }, { onCloneSquad(squad) },
                    { onEditSquad(squad) }, { pendingDeleteId = squad.id },
                    { onDeleteSquad(squad); pendingDeleteId = null },
                    { pendingDeleteId = null })
            }

            Text("Starter Templates", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            templates.forEach { squad ->
                CustomSquadCard(squad, selectedSquadId, isCustomSquadRecipeActive,
                    false, { onSelectSquad(squad) }, { onCloneSquad(squad) }, {}, {}, {}, {})
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun CustomSquadCard(
    squad: CustomSquad,
    selectedSquadId: String?,
    isCustomSquadRecipeActive: Boolean,
    confirmDelete: Boolean,
    onSelect: () -> Unit,
    onClone: () -> Unit,
    onEdit: () -> Unit,
    onRequestDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onCancelDelete: () -> Unit
) {
    val active = squad.id == selectedSquadId && isCustomSquadRecipeActive
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(if (active) 1.5.dp else 1.dp,
            if (active) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                SquadPill(squad.badge)
                Text(squad.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                SquadPill(if (active) "ACTIVE" else if (squad.isBuiltIn) "TEMPLATE" else "CUSTOM")
            }
            if (squad.description.isNotBlank()) {
                Text(squad.description, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(
                when (squad.pattern) {
                    CustomSquadPattern.PARALLEL_SPECIALISTS -> "Parallel · ${squad.members.size} specialists + Judge"
                    CustomSquadPattern.LEAD_AND_CRITICS -> "Lead + ${(squad.members.size - 1).coerceAtLeast(1)} critics + Judge"
                },
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                squad.members.forEach { member -> SquadPill(member.name) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                ZunoPrimaryButton(text = if (active) "Active" else "Use Squad", onClick = onSelect)
                TextButton(onClick = onClone) { Text("Clone") }
                if (!squad.isBuiltIn) {
                    TextButton(onClick = onEdit) { Text("Edit") }
                    if (confirmDelete) {
                        ZunoDestructiveButton(text = "Confirm", onClick = onConfirmDelete)
                        TextButton(onClick = onCancelDelete) { Text("Cancel") }
                    } else {
                        TextButton(onClick = onRequestDelete) { Text("Delete") }
                    }
                }
            }
        }
    }
}

@Composable
private fun SquadPill(label: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = RoundedCornerShape(50), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))) {
        Text(label, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CustomSquadEditorSheet(
    initialSquad: CustomSquad?,
    onSave: (CustomSquad) -> Unit,
    onDismiss: () -> Unit
) {
    val draftKey = initialSquad?.id ?: "new"
    var name by remember(draftKey) { mutableStateOf(initialSquad?.name.orEmpty()) }
    var badge by remember(draftKey) { mutableStateOf(initialSquad?.badge ?: "SQUAD") }
    var description by remember(draftKey) { mutableStateOf(initialSquad?.description.orEmpty()) }
    var pattern by remember(draftKey) { mutableStateOf(initialSquad?.pattern ?: CustomSquadPattern.PARALLEL_SPECIALISTS) }
    var judgeInstruction by remember(draftKey) { mutableStateOf(initialSquad?.judgeInstruction.orEmpty()) }
    var members by remember(draftKey) {
        mutableStateOf(initialSquad?.members ?: listOf(
            CustomSquadMember(UUID.randomUUID().toString(), "Specialist 1", "", SQUAD_TEMP_BALANCED),
            CustomSquadMember(UUID.randomUUID().toString(), "Specialist 2", "", SQUAD_TEMP_BALANCED)
        ))
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding()
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Text(if (initialSquad == null) "New Custom Squad" else "Edit Squad",
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(name, { name = it.take(48) }, modifier = Modifier.fillMaxWidth(),
                label = { Text("Squad Name") }, singleLine = true)
            OutlinedTextField(badge, { badge = it.take(12) }, modifier = Modifier.fillMaxWidth(),
                label = { Text("Badge") }, placeholder = { Text("CODE, QA") }, singleLine = true)
            OutlinedTextField(description, { description = it.take(160) }, modifier = Modifier.fillMaxWidth(),
                label = { Text("Description (Optional)") }, maxLines = 3)

            Text("Execution Pattern", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SquadPatternOption("Parallel Specialists + Judge",
                    pattern == CustomSquadPattern.PARALLEL_SPECIALISTS, Modifier.weight(1f)) {
                    pattern = CustomSquadPattern.PARALLEL_SPECIALISTS
                }
                SquadPatternOption("Lead + Critics + Judge",
                    pattern == CustomSquadPattern.LEAD_AND_CRITICS, Modifier.weight(1f)) {
                    pattern = CustomSquadPattern.LEAD_AND_CRITICS
                }
            }

            Text("Members (${members.size}/$MAX_CUSTOM_SQUAD_MEMBERS)",
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            members.forEachIndexed { index, member ->
                Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SquadPill(if (pattern == CustomSquadPattern.LEAD_AND_CRITICS) {
                                if (index == 0) "Lead · Wave 1" else "Critic · Wave 2"
                            } else "Specialist #${index + 1}")
                            Spacer(Modifier.weight(1f))
                            TextButton(enabled = index > 0, onClick = {
                                members = members.toMutableList().also { it.add(index - 1, it.removeAt(index)) }
                            }) { Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move member up", modifier = Modifier.size(18.dp)) }
                            TextButton(enabled = index < members.lastIndex, onClick = {
                                members = members.toMutableList().also { it.add(index + 1, it.removeAt(index)) }
                            }) { Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move member down", modifier = Modifier.size(18.dp)) }
                            IconButton(enabled = members.size > MIN_CUSTOM_SQUAD_MEMBERS,
                                onClick = { members = members.filterNot { it.id == member.id } }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove member")
                            }
                        }
                        OutlinedTextField(member.name, { value ->
                            members = members.map { if (it.id == member.id) it.copy(name = value.take(40)) else it }
                        }, modifier = Modifier.fillMaxWidth(), label = { Text("Member Name") }, singleLine = true)
                        OutlinedTextField(member.instruction, { value ->
                            members = members.map { if (it.id == member.id) it.copy(instruction = value.take(1000)) else it }
                        }, modifier = Modifier.fillMaxWidth(), label = { Text("Member Role Instruction") },
                            minLines = 2, maxLines = 4)
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf("Focused (0.2)" to SQUAD_TEMP_FOCUSED,
                                "Balanced (0.45)" to SQUAD_TEMP_BALANCED,
                                "Creative (0.75)" to SQUAD_TEMP_CREATIVE).forEach { (label, temperature) ->
                                SquadPatternOption(label, abs(member.temperature - temperature) < 0.12,
                                    Modifier.weight(1f)) {
                                    members = members.map { if (it.id == member.id) it.copy(temperature = temperature) else it }
                                }
                            }
                        }
                    }
                }
            }
            OutlinedButton(onClick = {
                members = members + CustomSquadMember(UUID.randomUUID().toString(),
                    "Specialist ${members.size + 1}", "", SQUAD_TEMP_BALANCED)
            }, enabled = members.size < MAX_CUSTOM_SQUAD_MEMBERS, modifier = Modifier.fillMaxWidth()) {
                Text("+ Add Member")
            }
            Text("Judge Instructions (Optional)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(judgeInstruction, { judgeInstruction = it.take(1200) },
                modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 4,
                placeholder = { Text("How should the Final Judge synthesize and format the answer?") })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel") }
                ZunoPrimaryButton(
                    text = "Save Squad",
                    onClick = {
                        onSave(sanitizeCustomSquad(CustomSquad(
                            id = initialSquad?.id ?: UUID.randomUUID().toString(),
                            name = name, badge = badge, description = description, pattern = pattern,
                            members = members, judgeInstruction = judgeInstruction, isBuiltIn = false
                        ), forceUserOwned = true))
                    },
                    enabled = name.isNotBlank() && members.size >= MIN_CUSTOM_SQUAD_MEMBERS &&
                        members.all { it.name.isNotBlank() && it.instruction.isNotBlank() },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SquadPatternOption(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(modifier = modifier, onClick = onClick,
        color = if (selected) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))) {
        Text(label, modifier = Modifier.padding(9.dp), style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
