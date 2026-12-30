package com.ahmedbadr.myai.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "memories", indices = [Index(value = ["status", "updatedAt"])])
data class MemoryEntity(
    @PrimaryKey val id: String,
    val title: String,
    val content: String,
    val category: String,
    val source: String,
    val status: String,
    val createdAt: Long,
    val updatedAt: Long
)
