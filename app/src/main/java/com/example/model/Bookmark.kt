package com.example.model

data class Bookmark(
    val title: String,
    val url: String,
    val iconEmoji: String = "🌐"
)

data class HistoryItem(
    val title: String,
    val url: String,
    val timestamp: Long = System.currentTimeMillis()
)
