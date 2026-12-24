package com.wdtt.client.report

/**
 * Takes out of a report what points at the user: first the values the app knows (the server,
 * the password, names), then everything that looks like an address, a link or a key, for what
 * it does not know, such as a server of a deleted profile. Errs on the side of cutting more.
 */
class ReportRedactor(known: List<Secret> = emptyList()) {
    /** [value] is replaced with ‹[label]›. */
    data class Secret(val value: String, val label: String)

    // Longer first: a whole address before the host inside it.
    private val secrets: List<Pair<Regex, String>> = known
        .map { Secret(it.value.trim(), it.label) }
        .filter { it.value.length >= MIN_KNOWN }
        .distinctBy { it.value.lowercase() }
        .sortedByDescending { it.value.length }
        .map { s ->
            // A name is cut as a word («Дом» stays inside «Домен»); anything longer wherever it is.
            val body = Regex.escape(s.value)
            val pattern = if (s.value.length < WORD_BELOW) "(?<![\\p{L}\\p{N}_])$body(?![\\p{L}\\p{N}_])" else body
            Regex(pattern, RegexOption.IGNORE_CASE) to "‹${s.label}›"
        }

    // The same address keeps its number in one report: which lines are about one address is seen.
    private val addresses = HashMap<String, String>()

    fun line(text: String): String {
        var s = text
        for ((find, with) in secrets) s = find.replace(s) { with }
        s = LINK.replace(s) { "‹ссылка›" }
        s = URL.replace(s) { m ->
            val host = m.groupValues[2].substringAfterLast('@').substringBefore(':')
            val rest = if (m.groupValues[3].length > 1) "/‹…›" else m.groupValues[3]
            "${m.groupValues[1]}://$host$rest"
        }
        s = MAIL.replace(s, "‹почта›")
        s = PAIR.replace(s) { m -> m.groupValues[1] + m.groupValues[2] + "‹скрыто›" }
        s = NAMED.replace(s) { m -> m.groupValues[1] + "‹скрыто›" }
        s = WG_KEY.replace(s, "‹ключ›")
        s = MAC.replace(s, "‹адрес устройства›")
        s = IPV4.replace(s) { m -> address(m.value) }
        s = IPV6.replace(s) { m -> if (looksV6(m.value)) address(m.value.lowercase()) else m.value }
        s = DOMAIN.replace(s) { m -> if (publicDomain(m.value)) m.value else "‹домен›" }
        s = PHONE.replace(s, "‹телефон›")
        s = LONG.replace(s) { m -> if (looksRandom(m.value)) "‹строка ${m.value.length}›" else m.value }
        return s
    }

    fun lines(all: List<String>): List<String> = all.map(::line)

    private fun address(ip: String): String {
        if (ip in PLAIN) return ip
        return addresses.getOrPut(ip) {
            val inner = LOCAL.any { ip.startsWith(it) } || (ip.startsWith("172.") && ip.split('.')[1].toIntOrNull() in 16..31)
            "‹${if (inner) "внутренний адрес" else "адрес"} ${addresses.size + 1}›"
        }
    }

    private companion object {
        const val MIN_KNOWN = 2
        const val WORD_BELOW = 8

        // Android compiles these with ICU, the tests with Java. Two differences that have bitten:
        // «[:» begins a class name there (so «[-:]», never «[:-]»), and \w and \b take Cyrillic.
        // tools/check_patterns.py tries every pattern of the app with ICU.

        /** Links of the app and of VK calls. */
        val LINK = Regex("(?:qwdtt|wdtt|wireguard)://\\S+|(?:https?://)?(?:[A-Za-z0-9_-]+\\.)*vk\\.(?:com|ru|me)/(?:call|join)\\S*", RegexOption.IGNORE_CASE)
        val URL = Regex("(?<![A-Za-z0-9_])(https?|wss?|turns?|socks5)://([^/\\s\"'<>?#]+)([^\\s\"'<>)\\]]*)", RegexOption.IGNORE_CASE)
        val MAIL = Regex("[A-Za-z0-9_.+-]+@[A-Za-z0-9_-]+\\.[A-Za-z0-9_.-]+")

        /** token=…, "password": "…", Authorization: Bearer … */
        val PAIR = Regex(
            "(?i)((?:[a-z_-]*(?:password|passwd|token|secret|session|credential|signature|api_?key|private_?key|public_?key|user_?id|device_?id|okjoinlink|hash|sid)|" +
                "authorization|cookie|username|ufrag|pwd|sig|пароль|хеш|ключ)[\"']?)(\\s*[=:]\\s*(?:bearer\\s+)?[\"']?)(?!‹)[^\\s\"',;&|)}]+",
        )

        /** Positional lines of the engine: the value has no name next to it. */
        val NAMED = Regex("(?i)((?:HASH_CHECK_START|HASH_CHECK|CAPTCHA_SOLVE)\\|[^|]*\\||Device ID:\\s*|Name:\\s*)(?!‹)[^|]+")
        val WG_KEY = Regex("(?<![A-Za-z0-9+/])[A-Za-z0-9+/]{42,}={1,2}")
        val MAC = Regex("(?<![A-Za-z0-9_:])(?:[0-9a-fA-F]{2}[-:]){5}[0-9a-fA-F]{2}(?![A-Za-z0-9_:])")
        val IPV4 = Regex("(?<![\\d.])(?:(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)\\.){3}(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)(?![\\d]|\\.\\d)")
        val IPV6 = Regex("(?<![A-Za-z0-9_:.])[0-9a-fA-F]{0,4}(?::[0-9a-fA-F]{0,4}){2,7}(?![A-Za-z0-9_:])")
        val DOMAIN = Regex(
            "(?<![A-Za-z0-9_.@-])(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+(?:ru|com|net|org|info|online|site|xyz|su|pro|me|io|space|top|store|club|app|dev|tech|cloud|" +
                "host|fun|link|live|biz|eu|de|nl|fi|se|ch|at|cz|lv|lt|ee|uk|us|fr|pl|kz|by|ua|tr|ge|am|xn--p1ai|рф)(?![A-Za-z0-9_-]|\\.[A-Za-z0-9_])",
            RegexOption.IGNORE_CASE,
        )
        val PHONE = Regex("(?<![A-Za-z0-9_+])(?:\\+7|8)[ (-]*9\\d{2}[ )-]*\\d{3}[ -]?\\d{2}[ -]?\\d{2}(?![A-Za-z0-9_])")
        val LONG = Regex("(?<![A-Za-z0-9_+-])[A-Za-z0-9+_-]{20,}={0,2}(?![A-Za-z0-9_+-])")

        /** Public resolvers: the same for everyone. */
        val PLAIN = setOf(
            "0.0.0.0", "127.0.0.1", "255.255.255.255", "8.8.8.8", "8.8.4.4", "1.1.1.1", "1.0.0.1", "9.9.9.9",
            "77.88.8.8", "77.88.8.1", "::1", "::",
        )
        val LOCAL = listOf("10.", "192.168.", "169.254.", "fc", "fd", "fe80", "100.64.")

        /** Services the app and the engine speak to themselves; any other name may be the user's server. */
        val PUBLIC = listOf(
            "vk.com", "vk.ru", "vkuser.net", "vkuserphoto.ru", "userapi.com", "okcdn.ru", "ok.ru", "mycdn.me", "mail.ru", "icq.net", "vkteams.ru",
            "github.com", "githubusercontent.com", "google.com", "gstatic.com", "googleapis.com", "yandex.ru", "ya.ru", "yandex.net",
            "cloudflare.com", "one.one", "gosuslugi.ru", "wikipedia.org", "telegram.org", "youtube.com", "android.com", "net.qwdttclient.app",
        )

        fun publicDomain(name: String): Boolean = name.lowercase().let { n -> PUBLIC.any { n == it || n.endsWith(".$it") } }

        /** «12:30:45» is a time and «Foo::bar» is code: an address has a double colon and a digit, or all eight parts. */
        fun looksV6(s: String): Boolean {
            val parts = s.split(':')
            return if ("::" in s) s.any { it.isDigit() } || s == "::" else parts.size == 8 && parts.all { it.isNotEmpty() }
        }

        /** A key or an identifier, not a name of a thread or of a class. */
        fun looksRandom(s: String): Boolean {
            if ("worker" in s || "Thread" in s || "thread" in s) return false
            return s.count { it.isDigit() } >= 3
        }
    }
}
