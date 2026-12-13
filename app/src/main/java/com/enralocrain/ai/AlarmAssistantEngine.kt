package com.enralocrain.ai

import java.util.Locale

enum class AssistantAction { CREATE, EDIT, DELETE, PAUSE, RESUME, LIST }

data class AssistantPlan(
    val action: AssistantAction,
    val alarm: ParsedAlarmCommand? = null,
    val targetQuery: String = ""
)

object AlarmAssistantEngine {
    fun understand(raw: String, now: Long = System.currentTimeMillis()): AssistantPlan? {
        val text = raw.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        if (text.isBlank()) return null

        if (listOf("show alarms", "list alarms", "my alarms", "all alarms", "alarms dikhao", "alarm dikhao", "mere alarms", "kitne alarms").any(text::contains)) {
            return AssistantPlan(AssistantAction.LIST)
        }

        val action = when {
            listOf("delete", "remove", "cancel", "hata do", "mita do", "khatam karo").any(text::contains) -> AssistantAction.DELETE
            listOf("pause", "disable", "band karo", "rok do", "off karo").any(text::contains) -> AssistantAction.PAUSE
            listOf("resume", "enable", "unpause", "chalao", "on karo", "dobara").any(text::contains) -> AssistantAction.RESUME
            listOf("edit", "change", "update", "modify", "badal do", "tabdeel", "kar do").any(text::contains) &&
                listOf("alarm", "reminder").any(text::contains) -> AssistantAction.EDIT
            else -> AssistantAction.CREATE
        }

        if (action == AssistantAction.CREATE) {
            val parsed = AlarmCommandParser.parse(raw, now) ?: return null
            return AssistantPlan(action, alarm = parsed)
        }

        val target = extractTarget(text)
        val parsed = if (action == AssistantAction.EDIT) AlarmCommandParser.parse(raw, now) else null
        if (action == AssistantAction.EDIT && parsed == null) return null
        return AssistantPlan(action, parsed, target)
    }

    private fun extractTarget(text: String): String {
        val cleaned = text
            .replace(Regex("""\\b(delete|remove|cancel|pause|disable|resume|enable|unpause|edit|change|update|modify|alarm|alarms|reminder|the|my|please|mera|meri|mere|ko|ka|ki|ke|do|kar|karo|hata|mita|band|off|on|dobara|badal|tabdeel)\\b"""), " ")
            .replace(Regex("""\\b(at|to|for|on|every|daily|weekly|monthly|yearly|roz|kal|tomorrow|baje|am|pm)\\b"""), " ")
            .replace(Regex("""\\b\\d{1,2}(:\\d{2})?\\b"""), " ")
            .replace(Regex("""\\s+"""), " ")
            .trim()
        return cleaned
    }
}
