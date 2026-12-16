package com.example.model

data class BugHuntCommand(
    val letter: Char,
    val tool: String,
    val category: String,
    val description: String,
    val hindiDesc: String,
    val commandTemplate: String,
    val isTbrowserNative: Boolean = false,
    val tags: List<String> = emptyList()
) {
    fun render(target: String): String {
        val cleanTarget = target.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
            .ifBlank { "example.com" }
        val fullUrl = if (target.startsWith("http://") || target.startsWith("https://")) {
            target.trim()
        } else {
            "https://$cleanTarget"
        }

        return commandTemplate
            .replace("{target}", cleanTarget)
            .replace("{domain}", cleanTarget)
            .replace("{url}", fullUrl)
    }
}
