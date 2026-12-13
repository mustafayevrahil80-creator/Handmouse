package com.mustafayev.companion

internal object OfflineReplies {
    fun answer(message: String): String {
        val text = message.trim()
        val normalized = text.lowercase()
        return when {
            normalized.matches(Regex("^(hi|hello|hey|good morning|good evening)[!. ]*$")) ->
                "Hello! I'm your offline voice companion. What would you like to talk about?"
            normalized.contains("how are you") ->
                "I'm here and ready to chat. I'm running offline, so my answers are simple."
            normalized.contains("your name") ->
                "I'm Photo Companion, an AI-generated voice, not the person in your photo."
            normalized.contains("thank") ->
                "You're welcome. I'm glad to keep you company."
            normalized.endsWith("?") ->
                "I heard your question: \"$text\". Offline mode has limited replies. Add your own AI provider in Settings for open-ended answers."
            else ->
                "I heard you say: \"$text\". I can chat in a basic way offline; add your own AI provider in Settings for more detailed conversation."
        }
    }
}
