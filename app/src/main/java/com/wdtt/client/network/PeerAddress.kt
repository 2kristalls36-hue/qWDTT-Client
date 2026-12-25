package com.wdtt.client

object PeerAddress {
    /** The ports of a qWDTT server: DTLS, RTP masking without DTLS, raw IP packets (what the app uses). */
    const val DTLS_PORT = 56000
    const val DIRECT_PORT = 56002
    const val RAW_PORT = 56003

    fun hasExplicitPort(peer: String): Boolean {
        val trimmed = peer.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.startsWith("[")) {
            val close = trimmed.indexOf(']')
            return close != -1 && trimmed.length > close + 1 && trimmed[close + 1] == ':'
        }
        val lastColon = trimmed.lastIndexOf(':')
        // Several colons without brackets: an IPv6 address, its last part is not a port.
        if (lastColon <= 0 || trimmed.indexOf(':') != lastColon) return false
        val portPart = trimmed.substring(lastColon + 1)
        return portPart.isNotEmpty() && portPart.all(Char::isDigit)
    }

    fun host(peer: String): String {
        val trimmed = peer.trim()
        if (trimmed.startsWith("[") && ']' in trimmed) return trimmed.substring(1, trimmed.indexOf(']'))
        if (!hasExplicitPort(trimmed)) return trimmed
        return trimmed.substring(0, trimmed.lastIndexOf(':'))
    }

    fun port(peer: String): Int? {
        val trimmed = peer.trim()
        if (!hasExplicitPort(trimmed)) return null
        return trimmed.substringAfterLast(':').toIntOrNull()
    }

    fun ensurePort(peer: String, defaultPort: Int): String {
        val trimmed = peer.trim()
        if (trimmed.isEmpty()) return trimmed
        if (hasExplicitPort(trimmed)) return trimmed
        return withPort(trimmed, defaultPort)
    }

    /** В отличие от [ensurePort] — всегда заменяет порт на [newPort], даже если он уже был указан. */
    fun withPort(peer: String, newPort: Int): String {
        val trimmed = peer.trim()
        if (trimmed.isEmpty()) return trimmed
        val host = host(trimmed)
        return if (host.contains(':')) "[$host]:$newPort" else "$host:$newPort"
    }

    /**
     * The ports of the server behind [peer], as the engine takes them (-diag-ports). The port of a
     * profile is the main one: the links of the server's bot carry it. Unless it is one of the others.
     */
    fun diagPorts(peer: String): String {
        val main = port(peer)?.takeIf { it != RAW_PORT && it != DIRECT_PORT } ?: DTLS_PORT
        return "dtls=$main,direct=$DIRECT_PORT,raw=$RAW_PORT"
    }

    /**
     * A server address as typed: an IPv4 or IPv6 address or a domain name, with or without
     * a port (IPv6 with a port in brackets).
     */
    fun isValidInput(peer: String): Boolean {
        val t = peer.trim()
        if (t.isEmpty() || t.any { it.isWhitespace() || it == '/' || it == '@' }) return false
        val explicit = hasExplicitPort(t)
        if (explicit && port(t) !in 1..65535) return false
        // IPv6 is typed in brackets and with a port: without them its last part may be meant as one.
        if (!explicit && t.contains(':')) return false
        val h = host(t)
        if (h.isEmpty()) return false
        if (h.contains(':')) return runCatching { java.net.InetAddress.getByName(h) is java.net.Inet6Address }.getOrDefault(false) && h.all { it.isLetterOrDigit() || it == ':' || it == '.' }
        val parts = h.split('.')
        if (parts.all { p -> p.isNotEmpty() && p.all(Char::isDigit) }) {
            return parts.size == 4 && parts.all { it.length <= 3 && it.toInt() in 0..255 }
        }
        val label = Regex("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?$", RegexOption.IGNORE_CASE)
        return parts.size >= 2 && parts.all { label.matches(it) } && parts.last().any { it.isLetter() }
    }

    fun httpEndpoint(peer: String, defaultPort: Int): String {
        val trimmed = peer.trim()
        val effectivePort = port(trimmed) ?: defaultPort
        val effectiveHost = host(trimmed)
        val hostForUrl = if (effectiveHost.contains(':')) "[$effectiveHost]" else effectiveHost
        return "$hostForUrl:$effectivePort"
    }
}
