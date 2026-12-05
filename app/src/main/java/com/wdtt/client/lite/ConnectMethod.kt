package com.wdtt.client.lite

/**
 * How the tunnel gets into VK (see CLAUDE.md, «Вход VK и ссылки на звонок»).
 *
 * - [Teams]: the engine registers a VK Teams guest and creates a call of its own for each
 *   group of streams; neither a VK account nor a call link is needed. The default since 1.5.
 *   When VK Teams gives no access and the VK account is signed in, the app connects through
 *   the account for that connection.
 * - [Account]: the VK account's calls (AccountCalls), 8 streams each.
 * - [CallLink]: a call link without the account (anonymous joining, closed by VK on
 *   02.12.2026); the old stream counts on one link.
 */
enum class ConnectMethod(internal val key: String, val title: String) {
    Teams("teams", "VK Teams"),
    Account("account", "Аккаунт VK"),
    CallLink("call_link", "Ссылка на звонок");

    companion object {
        val Default = Teams
        fun fromKey(key: String?): ConnectMethod? = entries.firstOrNull { it.key == key }
    }
}
