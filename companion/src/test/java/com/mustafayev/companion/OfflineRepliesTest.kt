package com.mustafayev.companion

import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineRepliesTest {
    @Test
    fun providesOfflineGreetingWithoutProviderCredentials() {
        assertTrue(OfflineReplies.answer("hello").contains("offline voice companion"))
    }

    @Test
    fun explainsOfflineLimitsForOpenEndedQuestions() {
        val answer = OfflineReplies.answer("What is the weather tomorrow?")
        assertTrue(answer.contains("Offline mode has limited replies"))
        assertTrue(answer.contains("Add your own AI provider"))
    }
}
