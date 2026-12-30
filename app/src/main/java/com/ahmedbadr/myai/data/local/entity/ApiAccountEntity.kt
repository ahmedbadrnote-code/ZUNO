package com.ahmedbadr.myai.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Stores account labels and a reference to a future encrypted-key entry.
 * The API key itself must never be stored in this table.
 */
@Entity(
    tableName = "api_accounts",
    indices = [Index(value = ["accountLabel"])]
)
data class ApiAccountEntity(
    @PrimaryKey val id: String,
    val accountLabel: String,
    val projectLabel: String,
    val secureKeyAlias: String,
    val isDefault: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long
)
