package com.wdtt.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The signed-in VK account from the users.get answer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VkAccountProfileTest {
    @Test fun readsTheUser() {
        val p = VkAccountProfile.parse(
            """{"response":[{"id":123456789,"first_name":"Иван","last_name":"Петров","can_access_closed":true}]}""",
        )
        assertEquals(VkAccountProfile.Profile(123456789, "Иван", "Петров"), p)
        assertEquals("Иван Петров", p!!.name)
        assertEquals("ИП", p.initials)
    }

    @Test fun nothingFromErrorsAndOddAnswers() {
        assertNull(VkAccountProfile.parse("""{"error":{"error_code":5,"error_msg":"User authorization failed"}}"""))
        assertNull(VkAccountProfile.parse("""{"response":[]}"""))
        assertNull(VkAccountProfile.parse("""{"response":[{"id":0}]}"""))
        assertNull(VkAccountProfile.parse("<html>"))
        assertNull(VkAccountProfile.parse(""))
    }

    @Test fun aNameMayBeMissing() {
        val p = VkAccountProfile.parse("""{"response":[{"id":42,"first_name":"Иван","last_name":""}]}""")!!
        assertEquals("Иван", p.name)
        assertEquals("И", p.initials)
        assertEquals("", VkAccountProfile.Profile(7, "", "").name)
    }
}
