package com.wdtt.client.profiles

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.ConnectionProfile
import com.wdtt.client.ProfilesStore
import com.wdtt.client.SubscriptionError
import com.wdtt.client.testing.FakeAndroidKeyStore
import com.wdtt.client.ui.profiles.homeTitle
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Profiles added again, brought up to date by a subscription and deleted. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ProfilesStoreTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store by lazy { ProfilesStore(context) }

    @Before fun keys() {
        FakeAndroidKeyStore.install()
        clear()
    }

    @After fun clear() = runBlocking {
        store.profiles.first().forEach { store.deleteProfile(it.id) }
    }

    private fun p(id: String, peer: String, password: String = "pass", group: String = "", name: String = id) =
        ConnectionProfile(id, name, peer, "", 9, 9000, password, groupId = group)

    /** Answers every request with [body], one after another. */
    private fun server(body: () -> Pair<Int, String>): Pair<ServerSocket, String> {
        val socket = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        thread(isDaemon = true) {
            while (!socket.isClosed) runCatching {
                socket.accept().use { s ->
                    val input = s.getInputStream().bufferedReader()
                    while (!input.readLine().isNullOrEmpty()) Unit
                    val (code, text) = body()
                    val bytes = text.toByteArray()
                    s.getOutputStream().run {
                        write("HTTP/1.1 $code X\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        write(bytes); flush()
                    }
                }
            }
        }
        return socket to "http://127.0.0.1:${socket.localPort}/sub"
    }

    @Test fun aConnectionAlreadyHereKeepsItsId() {
        val here = listOf(p("a", "203.0.113.1:56000"), p("b", "203.0.113.2"), p("s", "203.0.113.3", "old", group = "g"))
        val list = listOf(p("1", "203.0.113.1", name = "Новое имя"), p("2", "203.0.113.2", "other"), p("3", "203.0.113.9"))
        val m = ProfilesStore.merge(here, list, "")
        assertEquals(listOf("a", "2", "3"), m.saved.map { it.id })
        assertEquals("Новое имя", m.saved[0].name)
        assertEquals(mapOf("1" to "a", "2" to "2", "3" to "3"), m.ids)
        assertTrue("a list from a file deletes nothing", m.removed.isEmpty())
    }

    @Test fun aSubscriptionFollowsItsServer() {
        val here = listOf(p("a", "203.0.113.1", "p1", "g"), p("b", "203.0.113.2", "p2", "g"), p("c", "203.0.113.2", "own"))
        val m = ProfilesStore.merge(here, listOf(p("1", "203.0.113.2", "changed"), p("2", "203.0.113.5")), "g")
        assertEquals(listOf("b", "2"), m.saved.map { it.id })
        assertEquals(listOf("g", "g"), m.saved.map { it.groupId })
        assertEquals("changed", m.saved[0].password)
        assertEquals(listOf("a"), m.removed)
    }

    @Test fun twoProfilesOfOneServerStayApart() {
        val here = listOf(p("a", "203.0.113.1", "p1", "g"), p("b", "203.0.113.1", "p2", "g"))
        val m = ProfilesStore.merge(here, listOf(p("1", "203.0.113.1", "new"), p("2", "203.0.113.1", "p1")), "g")
        assertEquals(mapOf("1" to "b", "2" to "a"), m.ids)
        assertTrue(m.removed.isEmpty())
    }

    @Test fun aSubscriptionAddedAgain() = runBlocking {
        var list = """{"subscriptionName":"Сеть","profiles":[{"name":"А","peer":"203.0.113.1","password":"1"},{"name":"Б","peer":"203.0.113.2","password":"2"}]}"""
        val (socket, url) = server { 200 to list }
        socket.use {
            val loaded = store.loadSubscription(url).getOrThrow()
            assertEquals("Сеть", loaded.name)
            assertTrue("nothing is kept before it is added", store.profiles.first().isEmpty())
            val ids = store.addSubscription(loaded)
            val first = store.profiles.first()
            assertEquals(listOf("А", "Б"), first.map { it.name })
            assertEquals(first.map { it.id }, loaded.content.profiles.map { ids[it.id] })
            val id = first[1].id
            assertEquals(0, first[1].symbol)
            store.personalize(id, 0, 2, true, newName = "Личное имя")
            assertEquals("Б", store.getProfileOnce(id)!!.homeTitle())
            store.personalize(id, 5, 2, true)
            assertEquals("Личное имя", store.getProfileOnce(id)!!.homeTitle())
            store.personalize(id, 24, 0xFF3377AA.toInt(), false, mapOf(24 to "В пути"))
            assertEquals("В пути", store.getProfileOnce(id)!!.homeTitle())
            store.incrementProfileTraffic(id, 12.0)

            list = """{"subscriptionName":"Сеть","profiles":[{"name":"Б2","peer":"203.0.113.2","password":"новый"}]}"""
            store.addSubscription(store.loadSubscription(url).getOrThrow())
            val kept = store.profiles.first().single()
            assertEquals(first[1].id, kept.id)
            assertEquals("Б2", kept.name)
            assertEquals("В пути", kept.homeTitle())
            assertEquals(0xFF3377AA.toInt(), kept.tint)
            assertEquals("Б2", kept.copy(symbol = 0).homeTitle())
            assertEquals("Б2", kept.copy(symbol = Int.MAX_VALUE).homeTitle())
            assertEquals("новый", kept.password)
            assertEquals(12.0, kept.trafficMb, 0.001)
            assertEquals(1, store.subscriptions.first().size)
            assertTrue(store.isSubscriptionGroup(kept.groupId))

            // With its last profile the subscription goes too, its address with it.
            store.deleteProfile(kept.id)
            assertTrue(store.subscriptions.first().isEmpty())
        }
    }

    @Test fun resetLooksUpOnlyThisAccountAndKeepsANameForOfflineUse() = runBlocking {
        var body = """{"subscriptionName":"Сеть","profiles":[{"peer":"203.0.113.1","name":"А","password":"1"},{"peer":"203.0.113.1","name":"Б","password":"2"}]}"""
        val (socket, url) = server { 200 to body }
        socket.use {
            store.addSubscription(store.loadSubscription(url).getOrThrow())
            val (a, b) = store.profiles.first()
            store.personalize(b.id, 4, 3, true, mapOf(4 to "Мой"), "Своё имя")
            store.incrementProfileTraffic(b.id, 12.5)
            val before = store.getProfileOnce(b.id)!!
            body = """{"profiles":[{"peer":"203.0.113.1","name":"Другое","password":"1"}]}"""
            assertEquals("Б", store.defaultProfileName(before).name)
            body = """{"profiles":[{"peer":"203.0.113.1:56000","name":"С сервера","password":"2","workers":100}]}"""
            val preview = store.defaultProfileName(before)
            assertTrue(preview.fromServer)
            assertEquals("С сервера", preview.name)
            assertEquals(before, store.getProfileOnce(b.id))
            store.personalize(b.id, 0, 0, false, emptyMap(), preview.name, refreshedName = preview.name)
            val saved = store.getProfileOnce(b.id)!!
            assertEquals(before.copy(name = preview.name, subscriptionProfileName = preview.name,
                symbol = 0, tint = 0, pinned = false, iconNames = emptyMap()), saved)
            assertEquals(a, store.getProfileOnce(a.id))
            assertEquals("С сервера", saved.homeTitle())
            socket.close()
            store.personalize(b.id, 1, 1, true, newName = "Ещё раз")
            val offline = store.defaultProfileName(store.getProfileOnce(b.id)!!)
            assertTrue(!offline.fromServer)
            assertEquals(preview.name, offline.name)
        }
    }

    @Test fun buttonPreservesNameAndGivesCustomCaptionPriority() {
        val local = p("local", "203.0.113.1", name = "  анна  борисова ").copy(symbol = 21)
        assertEquals("анна  борисова", local.homeTitle())
        assertEquals("анна  борисова", local.copy(iconNames = mapOf(21 to "  ", 22 to "Ключ")).homeTitle())
        assertEquals("Офис VPN", local.copy(iconNames = mapOf(21 to "Офис VPN")).homeTitle())
        assertEquals("Дом  2  /  Восток", local.copy(name = "Дом  2  /  Восток").homeTitle())
        assertEquals("Дальний Восток", local.copy(symbol = 0, subscriptionProfileName = "Дальний Восток").homeTitle())
        assertEquals("А. Б.", local.copy(name = "А. Б.").homeTitle())
    }

    @Test fun localProfileKeepsItsFirstNameWithoutChangingItsHomeLabel() = runBlocking {
        val local = p("local", "203.0.113.3", name = "Первое")
        store.saveProfile(local)
        store.saveProfile(local.copy(name = "Второе"))
        store.personalize(local.id, 0, 0, false, newName = "Третье")
        val edited = store.getProfileOnce(local.id)!!
        assertEquals("Третье", edited.homeTitle())
        assertEquals("Первое", store.defaultProfileName(edited).name)
    }

    @Test fun subscriptionErrorsAreInWords() = runBlocking {
        suspend fun said(url: String) = store.loadSubscription(url).exceptionOrNull().let { assertTrue("$it", it is SubscriptionError); it!!.message }
        assertEquals("Адрес подписки должен начинаться с http:// или https://.", said("ftp://example.com"))
        // Not a word to VK: these addresses are never opened.
        for (call in listOf("https://vk.com/call/join/AbC-123", "vk.ru/call/join/AbC-123")) assertEquals(com.wdtt.client.lite.ProfileImport.CALL_LINK, said(call))
        for ((answer, text) in listOf(
            (404 to "нет") to "Не удалось загрузить подписку.",
            (200 to "<html></html>") to "По этому адресу нет профилей.",
            (200 to """[{"peer":"203.0.113.1","password":"1"}]""") to "В подписке не указано название.",
        )) {
            val (socket, url) = server { answer }
            socket.use { assertEquals(text, said(url)) }
        }
        assertTrue(store.profiles.first().isEmpty())
    }

    @Test fun trafficCountedWhileEditingStays() = runBlocking {
        val edited = p("a", "203.0.113.1")
        store.saveProfile(edited)
        store.incrementProfileTraffic("a", 5.0)
        store.saveProfile(edited.copy(name = "Имя"))
        val a = store.profiles.first().single()
        assertEquals("Имя", a.name)
        assertEquals(5.0, a.trafficMb, 0.001)
    }

    @Test fun trafficOfADeletedProfileGoesToTheDeviceOnly() = runBlocking {
        store.saveProfile(p("a", "203.0.113.1"))
        store.deleteProfile("a")
        val before = store.deviceTrafficMb.first()
        store.incrementProfileTraffic("a", 7.0)
        assertEquals(before + 7.0, store.deviceTrafficMb.first(), 0.001)
        assertTrue(store.profiles.first().isEmpty())
        assertNull(store.getProfileOnce("a"))
    }
}
