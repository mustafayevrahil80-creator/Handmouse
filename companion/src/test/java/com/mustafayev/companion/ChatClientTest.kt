package com.mustafayev.companion

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatClientTest {
    @Test
    fun acceptsSecureChatEndpoint() {
        assertEquals(
            "https://example.com/v1/chat/completions",
            ChatClient.validateEndpoint("  https://example.com/v1/chat/completions  ")
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInsecureEndpoint() {
        ChatClient.validateEndpoint("http://example.com/chat")
    }
}
