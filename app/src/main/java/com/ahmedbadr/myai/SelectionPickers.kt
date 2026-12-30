package com.ahmedbadr.myai

import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.ahmedbadr.myai.data.local.entity.ApiAccountEntity
import com.ahmedbadr.myai.data.local.entity.ConversationEntity

@Composable
internal fun ApiAccountPicker(
    accounts: List<ApiAccountEntity>,
    selectedAccountId: String?,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelect: (String) -> Unit
) {
    val selected = accounts.firstOrNull { it.id == selectedAccountId }
    OutlinedButton(
        enabled = accounts.isNotEmpty(),
        onClick = { onExpandedChange(true) }
    ) {
        Text(selected?.accountLabel ?: "Select account")
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { onExpandedChange(false) }) {
        accounts.forEach { account ->
            DropdownMenuItem(
                text = {
                    Text(
                        account.accountLabel +
                            if (account.isDefault) " • Default" else ""
                    )
                },
                onClick = {
                    onSelect(account.id)
                    onExpandedChange(false)
                }
            )
        }
    }
}

@Composable
internal fun ConversationPicker(
    conversations: List<ConversationEntity>,
    selectedConversationId: String?,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelect: (String) -> Unit
) {
    val selected = conversations.firstOrNull { it.id == selectedConversationId }
    OutlinedButton(
        enabled = conversations.isNotEmpty(),
        onClick = { onExpandedChange(true) }
    ) {
        Text(selected?.title?.let { if (it == "محادثة جديدة") "New conversation" else it } ?: "Conversations")
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { onExpandedChange(false) }) {
        conversations.forEach { conversation ->
            DropdownMenuItem(
                text = { Text(if (conversation.title == "محادثة جديدة") "New conversation" else conversation.title) },
                onClick = {
                    onSelect(conversation.id)
                    onExpandedChange(false)
                }
            )
        }
    }
}
