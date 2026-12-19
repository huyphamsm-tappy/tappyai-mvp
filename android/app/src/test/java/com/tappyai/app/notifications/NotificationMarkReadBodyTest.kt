package com.tappyai.app.notifications

import com.tappyai.app.reviews.data.MarkReadRequestDto
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** 01/12 (iOS d48c5ff): the server reads `{ids:[...]}`; any other key (`{id}`) reads as "mark ALL". */
class NotificationMarkReadBodyTest {
    @Test fun `marking one notification sends exactly ids as a list`() {
        val body = Json.encodeToString(MarkReadRequestDto(listOf("6b1d1f3e-0000-4000-8000-000000000001")))
        assertEquals("{\"ids\":[\"6b1d1f3e-0000-4000-8000-000000000001\"]}", body)
        assertFalse(body.contains("\"id\""))
    }
}
