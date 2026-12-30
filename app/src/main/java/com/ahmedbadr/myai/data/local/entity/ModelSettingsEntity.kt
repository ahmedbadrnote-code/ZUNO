package com.ahmedbadr.myai.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "model_settings")
data class ModelSettingsEntity(
    @PrimaryKey val modelId: String,
    val settingsJson: String,
    val updatedAt: Long
)
