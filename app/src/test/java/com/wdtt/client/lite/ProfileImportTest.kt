package com.wdtt.client.lite

import android.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the app makes of links, files and subscriptions. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ProfileImportTest {
    private val link = "qwdtt://config?peer=203.0.113.10&dtls_port=56010&workers=16&port=9001&pass=secret&name=%D0%94%D0%BE%D0%BC&dk=KEY"

    @Test fun aLinkKeepsItsPort() {
        val p = ProfileImport.parse(link)!!
        assertEquals("Дом", p.suggestedName)
        p.profiles.single().run {
            assertEquals("203.0.113.10:56010", peer)
            assertEquals("secret", password)
            assertEquals("KEY", diagKey)
            assertEquals(16, workersPerHash)
            assertEquals(9001, listenPort)
        }
        // A port of the address itself comes first.
        assertEquals("203.0.113.10:56001", ProfileImport.parse("qwdtt://config?peer=203.0.113.10:56001&dtls_port=56010&pass=x")!!.profiles.single().peer)
        assertEquals("203.0.113.10", ProfileImport.parse("qwdtt://config?peer=203.0.113.10&pass=x")!!.profiles.single().peer)
        assertEquals("[2001:db8::1]:56010", ProfileImport.parse("qwdtt://config?peer=2001:db8::1&server_port=56010&pass=x")!!.profiles.single().peer)
    }

    @Test fun severalLinksOneToALine() {
        val old = "wdtt://198.51.100.7:56000:56001:9000:pass-2:hash"
        val r = ProfileImport.parse("$link\n\nне ссылка\n$old\n")!!
        assertEquals(listOf("203.0.113.10:56010", "198.51.100.7:56000"), r.profiles.map { it.peer })
        assertEquals("pass-2", r.profiles[1].password)
        assertNull(r.suggestedName)
    }

    @Test fun jsonOfOneAndOfMany() {
        assertEquals("Один", ProfileImport.parse("""{"name":"Один","peer":"203.0.113.1:56000","pass":"p"}""")!!.suggestedName)
        val list = """{"subscriptionName":"Подписка","profiles":[{"name":"А","peer":"203.0.113.1","password":"p"},{"name":"без адреса"},{"peer":"203.0.113.2","password":"q"}]}"""
        val r = ProfileImport.parse(list)!!
        assertEquals("Подписка", r.suggestedName)
        assertEquals(listOf("А", "Профиль"), r.profiles.map { it.name })
        // The same in Base64, as subscriptions often come.
        val coded = ProfileImport.parse(Base64.encodeToString(list.toByteArray(), Base64.DEFAULT))!!
        assertEquals(listOf("203.0.113.1", "203.0.113.2"), coded.profiles.map { it.peer })
        // A mark at the start of a file saved on Windows.
        assertEquals(2, ProfileImport.parse("\uFEFF$list")!!.profiles.size)
    }

    @Test fun whatIsNotAProfile() {
        for (text in listOf("", "   ", "привет", "https://example.com/x", "{}", "[]", "{", "qwdtt://config?pass=x", "wdtt://1:2:3")) {
            assertNull(text, ProfileImport.parse(text))
        }
    }

    @Test fun aLinkToACallIsNotAProfile() {
        for (text in listOf(
            "https://vk.com/call/join/AbC_-123", "http://vk.com/call/join/AbC", "vk.com/call/join/AbC", "https://vk.ru/call/join/AbC?x=1",
            "vk.ru/call/join/AbC", "https://m.vk.com/call/join/AbC", "HTTPS://VK.COM/call/join/AbC", "  https://vk.ru/call/join/AbC\n",
            "Присоединяйтесь к звонку: https://vk.com/call/join/AbC",
        )) {
            assertTrue(text, ProfileImport.isCallLink(text))
            assertNull(text, ProfileImport.parse(text))
        }
        for (text in listOf("", "https://vk.com/id1", "https://example.com/sub?u=vk.com/call/join/AbC", "https://notvk.com/call/join/AbC")) {
            assertFalse(text, ProfileImport.isCallLink(text))
        }
    }

    /** Links made while the app connected through calls: the call is kept, the profile is added. */
    @Test fun aProfileWithACallInsideIsAdded() {
        val call = "https://vk.com/call/join/AbC"
        for (text in listOf(
            "qwdtt://config?name=x&peer=203.0.113.10%3A56000&hashes=https%3A%2F%2Fvk.com%2Fcall%2Fjoin%2FAbC&pass=p",
            "qwdtt://config?name=x&peer=203.0.113.10:56000&hashes=$call&pass=p",
            """{"name":"x","peer":"203.0.113.10:56000","hashes":"$call","password":"p"}""",
        )) {
            val p = ProfileImport.parse(text)!!.profiles.single()
            assertEquals(listOf("203.0.113.10:56000", call, "p"), listOf(p.peer, p.vkHashes, p.password))
        }
        assertEquals("AbC", ProfileImport.parse("wdtt://203.0.113.10:56000:56001:9000:p:AbC")!!.profiles.single().vkHashes)
    }

    @Test fun aFileTooLongIsNotRead() {
        assertEquals("текст", ProfileImport.readText("текст".byteInputStream()))
        assertNull(ProfileImport.readText(ByteArray(3 * 1024 * 1024).inputStream()))
    }
}
