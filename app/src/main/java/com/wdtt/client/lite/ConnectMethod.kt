package com.wdtt.client.lite

/**
 * How the tunnel gets into VK (see CLAUDE.md, «Вход VK и ссылки на звонок»).
 *
 * - [Teams]: the engine registers a VK Teams guest and creates a call of its own for each
 *   group of streams; neither a VK account nor a call link is needed. The default since 1.4.
 *   When VK Teams gives no access and the VK account is signed in, the app connects through
 *   the account for that connection.
 * - [Account]: the VK account's calls (AccountCalls), 8 streams each.
 *
 * Until 1.6.0 there was a third way, a call link without the account: VK closed anonymous
 * joining on 02.12.2026.
 */
enum class ConnectMethod(internal val key: String, val title: String) {
    Teams("teams", "VK Teams"),
    Account("account", "Аккаунт VK");

    companion object {
        val Default = Teams
        fun fromKey(key: String?): ConnectMethod? = entries.firstOrNull { it.key == key }
    }
}
