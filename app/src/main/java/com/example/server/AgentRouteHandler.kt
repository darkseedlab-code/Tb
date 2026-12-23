package com.example.server

import com.example.util.GroqAgentManager
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

/**
 * Modular HTTP route handler for the Groq AI Browser Agent (`/agent/...`, 6 routes).
 */
object AgentRouteHandler {

    private val ROUTES = setOf(
        "/agent/status",
        "/agent/chat",
        "/agent/history",
        "/agent/sessions",
        "/agent/clear",
        "/agent/command"
    )

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val chatReqAdapter = moshi.adapter(ChatRequestBody::class.java)
    private val cmdRespAdapter = moshi.adapter(CommandCheckBody::class.java).indent("  ")
    private val chatRespAdapter = moshi.adapter(ChatResponseBody::class.java).indent("  ")

    @JsonClass(generateAdapter = false)
    data class ChatRequestBody(
        val prompt: String? = null,
        val session: String? = null,
        val model: String? = null,
        val provider: String? = null,
        val apiKey: String? = null,
        val geminiApiKey: String? = null,
        val reset: Boolean? = null,
        val command: String? = null
    )

    @JsonClass(generateAdapter = false)
    data class CommandCheckBody(
        val status: String,
        val allowed: Boolean,
        val privileged: Boolean,
        val command: String,
        val reason: String
    )

    @JsonClass(generateAdapter = false)
    data class ToolCallBody(
        val command: String,
        val reason: String,
        val allowed: Boolean,
        val privileged: Boolean,
        val validation: String
    )

    @JsonClass(generateAdapter = false)
    data class ChatResponseBody(
        val status: String,
        val session: String,
        val model: String,
        val content: String,
        val toolCalls: List<ToolCallBody>,
        val historyFile: String,
        val messageCount: Int,
        val error: String? = null
    )

    fun canHandle(path: String): Boolean = path in ROUTES

    suspend fun handle(
        path: String,
        queryParams: Map<String, String>,
        payload: String?,
        headerApiKey: String? = null,
        headerGeminiKey: String? = null,
        headerProvider: String? = null
    ): RouteReply {
        val bodyObj = parseBody(payload)
        return when (path) {
            "/agent/status" -> {
                val session = queryParams["session"] ?: GroqAgentManager.DEFAULT_SESSION
                val provider = queryParams["provider"] ?: headerProvider ?: bodyObj?.provider
                val model = queryParams["model"] ?: bodyObj?.model ?: ""
                val body = GroqAgentManager.getStatusJson(
                    session = session,
                    overrideKey = headerApiKey,
                    model = model,
                    provider = provider,
                    overrideGeminiKey = headerGeminiKey ?: bodyObj?.geminiApiKey
                )
                RouteReply(200, "application/json; charset=utf-8", body, "Agent status ($session)")
            }

            "/agent/history" -> {
                val session = queryParams["session"] ?: GroqAgentManager.DEFAULT_SESSION
                val limit = queryParams["limit"]?.toIntOrNull() ?: 50
                val body = GroqAgentManager.getHistoryJson(session, limit)
                RouteReply(200, "application/json; charset=utf-8", body, "Agent history ($session)")
            }

            "/agent/sessions" -> {
                val body = GroqAgentManager.listSessionsJson()
                RouteReply(200, "application/json; charset=utf-8", body, "Agent sessions")
            }

            "/agent/clear" -> {
                val session = queryParams["session"]
                    ?: bodyObj?.session
                    ?: GroqAgentManager.DEFAULT_SESSION
                val body = GroqAgentManager.clearSession(session)
                RouteReply(200, "application/json; charset=utf-8", body, "Agent history cleared ($session)")
            }

            "/agent/command" -> {
                val cmd = queryParams["cmd"]
                    ?: queryParams["command"]
                    ?: bodyObj?.command
                    ?: payload.orEmpty()
                val res = GroqAgentManager.validateTbrowserCommand(cmd)
                val body = cmdRespAdapter.toJson(
                    CommandCheckBody(
                        status = if (res.allowed) "ok" else "blocked",
                        allowed = res.allowed,
                        privileged = res.isPrivileged,
                        command = res.normalizedCommand,
                        reason = res.reason
                    )
                )
                RouteReply(
                    if (res.allowed) 200 else 403,
                    "application/json; charset=utf-8",
                    body,
                    if (res.allowed) "Agent cmd allowed" else "Agent cmd blocked",
                    isSuccess = res.allowed
                )
            }

            "/agent/chat" -> {
                val prompt = bodyObj?.prompt
                    ?: queryParams["prompt"]
                    ?: payload?.takeIf { !it.trimStart().startsWith("{") }
                    ?: ""
                if (prompt.isBlank()) {
                    return RouteReply(
                        400,
                        "application/json; charset=utf-8",
                        """{"status":"error","message":"Missing 'prompt'"}""",
                        "Agent chat missing prompt",
                        isSuccess = false
                    )
                }
                val session = bodyObj?.session ?: queryParams["session"] ?: GroqAgentManager.DEFAULT_SESSION
                val provider = bodyObj?.provider ?: queryParams["provider"] ?: headerProvider
                val model = bodyObj?.model ?: queryParams["model"] ?: ""
                val keyOverride = headerApiKey ?: bodyObj?.apiKey
                val geminiKeyOverride = headerGeminiKey ?: bodyObj?.geminiApiKey
                val reset = bodyObj?.reset ?: queryParams["reset"]?.toBooleanStrictOrNull() ?: false

                val reply = GroqAgentManager.chatWithHistory(
                    prompt = prompt,
                    session = session,
                    model = model,
                    overrideKey = keyOverride,
                    resetSession = reset,
                    provider = provider,
                    overrideGeminiKey = geminiKeyOverride
                )
                val toolBodies = reply.toolCalls.map { (cmd, reason) ->
                    val check = GroqAgentManager.validateTbrowserCommand(cmd)
                    ToolCallBody(
                        command = check.normalizedCommand,
                        reason = reason,
                        allowed = check.allowed,
                        privileged = check.isPrivileged,
                        validation = check.reason
                    )
                }
                val json = chatRespAdapter.toJson(
                    ChatResponseBody(
                        status = if (reply.success) "ok" else "error",
                        session = reply.session,
                        model = reply.model,
                        content = reply.content,
                        toolCalls = toolBodies,
                        historyFile = reply.historyFile,
                        messageCount = reply.messageCount,
                        error = reply.error
                    )
                )
                RouteReply(
                    if (reply.success) 200 else 502,
                    "application/json; charset=utf-8",
                    json,
                    if (reply.success) "Agent chat (${reply.session})" else "Agent chat error",
                    isSuccess = reply.success
                )
            }

            else -> RouteReply(
                404,
                "application/json; charset=utf-8",
                """{"status":"error","message":"Unknown agent route: $path"}""",
                "Agent 404",
                isSuccess = false
            )
        }
    }

    private fun parseBody(payload: String?): ChatRequestBody? {
        if (payload.isNullOrBlank() || !payload.trimStart().startsWith("{")) return null
        return try {
            chatReqAdapter.fromJson(payload)
        } catch (_: Exception) {
            null
        }
    }
}
