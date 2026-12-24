package com.wdtt.client.report

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.util.Base64
import java.util.zip.GZIPInputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class ReportTest {
    private val redactor = ReportRedactor(
        listOf(
            ReportRedactor.Secret("vpn.example.net:56000", "сервер"),
            ReportRedactor.Secret("vpn.example.net", "сервер"),
            ReportRedactor.Secret("Hunter-2", "пароль"),
            ReportRedactor.Secret("Дом", "сеть Wi‑Fi"),
            ReportRedactor.Secret("Имя", "аккаунт VK"),
            ReportRedactor.Secret("AbCd_ef-12", "ссылка на звонок"),
        ),
    )

    private fun cut(line: String) = redactor.line(line)

    @Test fun knownValuesGo() {
        assertEquals("Пир: ‹сервер›", cut("Пир: vpn.example.net:56000"))
        assertEquals("host ‹сервер›, ‹пароль›", cut("host VPN.example.net, Hunter-2"))
        assertEquals("сеть «‹сеть Wi‑Fi›», Домен цел", cut("сеть «Дом», Домен цел"))
        assertEquals("x/‹ссылка на звонок›?a", cut("x/AbCd_ef-12?a"))
    }

    @Test fun whatLooksPrivateGoes() {
        val secret = listOf(
            "dial udp 203.0.113.77:56000: timeout" to "203.0.113.77",
            "addr 2001:db8:12::5 lost" to "2001:db8",
            "IP = 10.66.66.17/32" to "10.66.66.17",
            "qwdtt://import?pw=1&x=2" to "import",
            "https://vk.com/call/join/abcDEF123" to "abcDEF123",
            "access_token=vk1.a.QWE" to "vk1",
            "{\"password\": \"qwe rty\"}" to "\"qwe",
            "Authorization: Bearer abc.def" to "abc",
            "Device ID: phone-of-someone" to "phone",
            "HASH_CHECK|1|someHash|ok" to "someHash",
            "[ГРУППА #1] Запрос кредов (хеш: abCD12...)" to "abCD",
            "user_id=12345" to "12345",
            "key aGVsbG8gd29ybGQgaGVsbG8gd29ybGQgaGVsbG8gISE=" to "aGVsbG8",
            "id 550e8400-e29b-41d4-a716-446655440000" to "550e",
            "lookup old-server.example.org: no such host" to "old-server",
            "mail someone@example.org" to "someone",
            "тел. +7 912 345-67-89" to "345",
            "https://panel.example.com/sub/AAA?t=1" to "AAA",
        )
        for ((line, part) in secret) assertFalse("$line -> ${cut(line)}", part in cut(line))
    }

    @Test fun usefulLinesStay() {
        val plain = listOf(
            "===== 15:42:20.901 запуск клиента: режим raw, потоков 16 =====",
            "2026/12/24 12:30:45 [СТАТИСТИКА] Активных: 16 | 12.5 МБ",
            "java.net.SocketTimeoutException: timeout",
            "\tat com.wdtt.client.tunnel.TunnelManager\$start\$1.invokeSuspend(TunnelManager.kt:853)",
            "[СЕТЬ] адрес изменился (epoch 12)",
            "Поток: DefaultDispatcher-worker-12",
            "lookup calls.okcdn.ru: no such host",
            "DNS 77.88.8.8",
            "[UPDATE] latest 1.6.0, installed 1.5.1",
            "kotlinx.coroutines.scheduling.CoroutineScheduler\$Worker.run",
        )
        for (line in plain) assertEquals(line, cut(line))
    }

    @Test fun oneAddressKeepsItsNumber() {
        val r = ReportRedactor()
        assertEquals("‹адрес 1› ‹адрес 2› ‹адрес 1›", r.line("203.0.113.1 203.0.113.2 203.0.113.1"))
        assertEquals("‹внутренний адрес 3›", r.line("192.168.1.5"))
    }

    @Test fun onlyTheKeyOpens() {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(3072) }.generateKeyPair()
        val text = "Привет\nотчёт"
        val body = ReportSeal.seal(text, pair.public)
        assertTrue(body.startsWith("```\nqwdtt-report:1\n"))
        assertFalse("Привет" in body)
        val (w, n, s) = body.lines()[2].split('.').map { Base64.getDecoder().decode(it) }
        val key = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding").run { init(Cipher.DECRYPT_MODE, pair.private, ReportSeal.OAEP); doFinal(w) }
        val packed = Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, n)); doFinal(s)
        }
        assertEquals(text, GZIPInputStream(packed.inputStream()).readBytes().toString(Charsets.UTF_8))
    }

    /** The longest report still fits into the text of one issue; its newest lines are the ones kept. */
    @Test fun aLongJournalFitsOneIssue() {
        val random = java.util.Random(1)
        val log = List(9000) { i -> "$i " + String(CharArray(90) { 'а' + random.nextInt(32) }) }
        val report = ReportBuilder.compose(listOf("Шапка"), "Журнал", log, ReportRedactor())
        val body = ReportSeal.seal(report.text(String(CharArray(1000) { 'а' + random.nextInt(32) })))
        assertTrue("${body.length}", body.length in 50_000..65_000)
        assertEquals("Шапка", report.lines.first())
        assertTrue(report.lines.any { it.startsWith("… пропущено строк: ") })
        assertTrue(report.lines.last().startsWith("8999 "))
        // For the check of the whole way with tools/open.mjs.
        System.getenv("REPORT_SAMPLE")?.let { java.io.File(it).writeText(ReportSeal.seal(report.text("Проверка пути отчёта"))) }
    }

    @Test fun wordsAreCleanedToo() {
        val report = ReportBuilder.compose(emptyList(), "Журнал", emptyList(), redactor)
        assertEquals("Что произошло: не работает ‹сервер›", report.text(" не работает vpn.example.net ").lines()[0])
        assertEquals("Записей нет.", report.lines.last())
        assertEquals("Что произошло: —", report.comment("  "))
    }

    /** Android reads «[:» as the beginning of a class name and refuses the pattern: 1.6.0b №17 fell on it. */
    @Test fun noPatternBreaksOnAndroid() {
        val bad = java.io.File("src/main/java").walk().filter { it.extension == "kt" }.flatMap { f ->
            f.readLines().filter { !it.trim().startsWith("//") && "\"" in it && Regex("""\[\^?:""").containsMatchIn(it.substringAfter("\"")) }.map { "${f.name}: $it" }
        }.toList()
        assertEquals(emptyList<String>(), bad)
    }

    @Test fun addressesNextToRussianLettersAreCutToo() {
        val r = ReportRedactor()
        val s = r.line("адресAA:BB:CC:DD:EE:FFи aa-bb-cc-dd-ee-ff, серверhttps://host.example.ru/x, тел89161234567ок")
        for (left in listOf("BB:CC", "bb-cc", "host.example", "9161234567")) assertTrue("$left: $s", left !in s)
    }
}
