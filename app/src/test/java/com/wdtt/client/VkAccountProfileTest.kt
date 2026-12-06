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

    @Test fun readsThePhoto() {
        val p = VkAccountProfile.parse(
            """{"response":[{"id":7,"first_name":"Иван","last_name":"Петров","has_photo":1,"photo_200":"https://sun1-2.userapi.com/s/v1/ig2/abc.jpg?size=200x200&quality=95"}]}""",
        )!!
        assertEquals("https://sun1-2.userapi.com/s/v1/ig2/abc.jpg?size=200x200&quality=95", p.photo)
    }

    @Test fun noPhotoForTheStubOrPlainHttp() {
        fun photo(fields: String) = VkAccountProfile.parse("""{"response":[{"id":7,"first_name":"И","last_name":"П",$fields}]}""")!!.photo
        assertEquals("", photo(""""has_photo":0,"photo_200":"https://sun1-2.userapi.com/x.jpg""""))
        assertEquals("", photo(""""photo_200":"https://vk.com/images/camera_200.png""""))
        assertEquals("", photo(""""photo_200":"https://vk.ru/images/deactivated_200.png""""))
        assertEquals("", photo(""""photo_200":"http://sun1-2.userapi.com/x.jpg""""))
        assertEquals("", photo(""""photo_200":"not an address""""))
        assertEquals("", photo(""""has_photo":1"""))
    }

    @Test fun aNameMayBeMissing() {
        val p = VkAccountProfile.parse("""{"response":[{"id":42,"first_name":"Иван","last_name":""}]}""")!!
        assertEquals("Иван", p.name)
        assertEquals("И", p.initials)
        assertEquals("", VkAccountProfile.Profile(7, "", "").name)
    }
}
