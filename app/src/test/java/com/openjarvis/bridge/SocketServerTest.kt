package com.openjarvis.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SocketServerTest {

    @Test
    fun `parseRequest with valid JSON returns command and requestId`() {
        val result = SocketServer.parseRequest("""{"cmd":"open chrome","requestId":"abc123"}""")

        assertEquals("abc123", result?.first)
        assertEquals("open chrome", result?.second)
    }

    @Test
    fun `parseRequest with missing command or invalid JSON returns null`() {
        assertNull(SocketServer.parseRequest("""{"requestId":"abc123"}"""))
        assertNull(SocketServer.parseRequest("not json"))
    }

    @Test
    fun `parseRequest defaults a missing requestId to empty`() {
        val result = SocketServer.parseRequest("""{"cmd":"status"}""")

        assertEquals("", result?.first)
        assertEquals("status", result?.second)
    }

    @Test
    fun `parseRequest preserves request IDs and special commands`() {
        for (command in listOf("status", "history", "memory", "providers")) {
            val result = SocketServer.parseRequest("""{"cmd":"$command","requestId":"id"}""")

            assertEquals("id", result?.first)
            assertEquals(command, result?.second)
        }
    }

    @Test
    fun `parseRequest rejects malformed JSON`() {
        for (input in listOf("", "{", """{"cmd":""", "null", "[][]")) {
            assertNull("Should return null for: $input", SocketServer.parseRequest(input))
        }
    }

    @Test
    fun `escapeJson escapes special characters`() {
        val escaped = SocketServer.escapeJson("hello\nworld\"test\tvalue")

        assertTrue(escaped.contains("\\n"))
        assertTrue(escaped.contains("\\\""))
        assertTrue(escaped.contains("\\t"))
    }

    @Test
    fun `createErrorResponse formats an error response`() {
        val response = SocketServer.createErrorResponse("req123", "test error")

        assertTrue(response.contains("req123"))
        assertTrue(response.contains("error"))
        assertTrue(response.contains("test error"))
        assertFalse(response.contains("success"))
    }
}
