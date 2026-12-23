package com.enralocrain.ai

/** Central policy gate: the app must never submit a paid model identifier. */
internal object FreeModelPolicy {
    private val allowedId = Regex("^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+:free$")

    fun isAllowed(modelId: String): Boolean = allowedId.matches(modelId)

    fun filter(modelIds: Iterable<String>): List<String> =
        modelIds.filter(::isAllowed).distinct()
}
