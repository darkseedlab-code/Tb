package com.example.model

import java.util.UUID

data class CommandLogItem(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val method: String,
    val endpoint: String,
    val payload: String? = null,
    val statusCode: Int = 200,
    val responseSummary: String = "OK",
    val durationMs: Long = 0,
    val isSuccess: Boolean = true,
    val clientIp: String? = null,
    val errorMessage: String? = null
)
