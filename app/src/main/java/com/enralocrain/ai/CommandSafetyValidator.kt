package com.enralocrain.ai

/**
 * A local safety gate for natural-language alarm commands.
 *
 * This class never writes to the database or schedules alarms. It only checks
 * whether a command is sufficiently clear to be passed to the existing engine.
 */
sealed interface CommandCheck {
    data class Ready(val command: String) : CommandCheck
    data class NeedsClarification(val reason: String) : CommandCheck
}

object CommandSafetyValidator {
    private const val MAX_COMMAND_LENGTH = 500

    private val createWords = listOf(
        "set", "create", "add", "make", "remind", "alarm laga", "alarm lagao",
        "alarm laga do", "reminder laga", "yaad dilana", "yaad dila"
    )
    private val deleteWords = listOf("delete", "remove", "cancel", "hata do", "mita do", "khatam karo")
    private val pauseWords = listOf("pause", "disable", "band karo", "rok do", "off karo")
    private val resumeWords = listOf("resume", "enable", "unpause", "chalao", "on karo", "dobara chalao")
    private val editWords = listOf("edit", "change", "update", "modify", "badal do", "tabdeel karo")

    private val clockTime = Regex(
        """(?<!\\d)(\\d{1,2})(?::([0-5]\\d))?\\s*(am|pm|baje)\\b""",
        RegexOption.IGNORE_CASE
    )
    private val relativeTime = Regex(
        """\\b(?:in\\s+)?\\d+\\s+(?:minutes?|mins?|hours?|days?|ghantay?|ghante|din)(?:\\s+baad)?\\b""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Returns Ready only when the existing local command engine can safely
     * interpret the request. Unclear commands are not silently guessed.
     */
    fun inspect(raw: String): CommandCheck {
        val command = raw.trim().replace(Regex("\\s+"), " ")
        if (command.isBlank()) {
            return CommandCheck.NeedsClarification("Pehle command likhein.")
        }
        if (command.length > MAX_COMMAND_LENGTH) {
            return CommandCheck.NeedsClarification(
                "Command bohat lamba hai. Isay 500 characters se chhota karein."
            )
        }

        val lower = command.lowercase()
        val actionCount = listOf(
            createWords.any(lower::contains),
            deleteWords.any(lower::contains),
            pauseWords.any(lower::contains),
            resumeWords.any(lower::contains),
            editWords.any(lower::contains)
        ).count { it }

        if (actionCount > 1) {
            return CommandCheck.NeedsClarification(
                "Is command mein multiple actions hain. Ek waqt mein sirf ek action likhein."
            )
        }

        val isList = listOf(
            "show alarms", "list alarms", "my alarms", "all alarms",
            "alarms dikhao", "alarm dikhao", "mere alarms", "kitne alarms"
        ).any(lower::contains)

        if (isList) return CommandCheck.Ready(command)

        val isManagementAction = deleteWords.any(lower::contains) ||
            pauseWords.any(lower::contains) ||
            resumeWords.any(lower::contains)

        if (isManagementAction) {
            return if (AlarmAssistantEngine.understand(command) != null) {
                CommandCheck.Ready(command)
            } else {
                CommandCheck.NeedsClarification("Kis alarm par action karna hai? Alarm ka unique naam likhein.")
            }
        }

        val times = clockTime.findAll(lower).toList()
        val relativeTimes = relativeTime.findAll(lower).toList()
        if (times.size + relativeTimes.size > 1) {
            return CommandCheck.NeedsClarification(
                "Command mein ek se zyada waqt nazar aa rahe hain. Sirf ek exact time dein."
            )
        }

        if (times.isEmpty() && relativeTimes.isEmpty()) {
            return CommandCheck.NeedsClarification(
                "Alarm ka waqt missing hai. Misal: 'Kal subah 6 baje alarm laga do'."
            )
        }

        val parsed = AlarmCommandParser.parse(command)
        return if (parsed != null) {
            CommandCheck.Ready(command)
        } else {
            CommandCheck.NeedsClarification(
                "Waqt samajh nahi aaya. 24-hour time ya AM/PM ke sath dobara likhein."
            )
        }
    }
}
