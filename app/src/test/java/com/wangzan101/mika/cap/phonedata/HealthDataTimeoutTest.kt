package com.wangzan101.mika.cap.phonedata

import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthDataTimeoutTest {
    /** 读到点:失败、错误码 health_timeout、写明可重试(读没有副作用)。 */
    @Test fun readTimeoutIsARetryableFailure() {
        val r = healthReadTimeout()
        assertFalse(r["ok"]!!.jsonPrimitive.booleanOrNull!!)
        assertEquals("health_timeout", r["error"]!!.jsonPrimitive.content)
        assertTrue(r["message"]!!.jsonPrimitive.content.contains("try again"))
    }

    /** 写到点:不算失败,但必须标 state_change_unconfirmed,并要求先读回再决定重写(写可能已经成了,盲写会重复)。 */
    @Test fun writeTimeoutIsSubmittedButUnconfirmed() {
        val r = healthWriteUnconfirmed("steps", 500.0)
        assertTrue(r["ok"]!!.jsonPrimitive.booleanOrNull!!)
        assertEquals("submitted", r["status"]!!.jsonPrimitive.content)
        assertFalse(r["changed"]!!.jsonPrimitive.booleanOrNull!!)
        assertFalse(r["verified"]!!.jsonPrimitive.booleanOrNull!!)
        assertTrue(r["state_change_unconfirmed"]!!.jsonPrimitive.booleanOrNull!!)
        val note = r["note"]!!.jsonPrimitive.content
        assertTrue(note.contains("steps"))
        assertTrue(note.contains("before writing again"))
    }
}
