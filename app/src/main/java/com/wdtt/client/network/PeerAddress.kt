package com.wdtt.client

object PeerAddress {
    fun hasExplicitPort(peer: String): Boolean {
        val trimmed = peer.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.startsWith("[")) {
            val close = trimmed.indexOf(']')
            return close != -1 && trimmed.length > close + 1 && trimmed[close + 1] == ':'
        }
        val lastColon = trimmed.lastIndexOf(':')
        if (lastColon <= 0) return false
        val portPart = trimmed.substring(lastColon + 1)
        return portPart.isNotEmpty() && portPart.all(Char::isDigit)
    }

    fun host(peer: String): String {
        val trimmed = peer.trim()
        if (!hasExplicitPort(trimmed)) return trimmed
        if (trimmed.startsWith("[")) {
            val close = trimmed.indexOf(']')
            return trimmed.substring(1, close)
        }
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
        return "$trimmed:$defaultPort"
    }

    /** В отличие от [ensurePort] — всегда заменяет порт на [newPort], даже если он уже был указан. */
    fun withPort(peer: String, newPort: Int): String {
        val trimmed = peer.trim()
        if (trimmed.isEmpty()) return trimmed
        return "${host(trimmed)}:$newPort"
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
        if (!explicit && t.startsWith("[")) return false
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
