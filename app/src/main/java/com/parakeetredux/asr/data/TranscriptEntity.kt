package com.parakeetredux.asr.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "transcripts")
data class TranscriptEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val transcript: String,
    val createdAtMs: Long,
    val durationMs: Long,
    val wordCount: Int,
    val charCount: Int,
    val audioFilename: String? = null,
    val modelVersion: String,
    val processingDurationMs: Long
)
