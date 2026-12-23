package com.enralocrain.ai

/** Central policy gate: the app must never submit a paid model identifier. */
internal object FreeModelPolicy {
    fun isAllowed(modelId: String): Boolean =
        modelId.isNotBlank() && modelId.endsWith(":free") && !modelId.contains(" ")

    fun filter(modelIds: Iterable<String>): List<String> =
        modelIds.filter(::isAllowed).distinct()
}
