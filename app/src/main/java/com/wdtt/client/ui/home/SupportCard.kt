package com.wdtt.client.ui.home

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.theme.isDarkSurface

/**
 * The words of the voluntary support, the same in the settings and in «О приложении».
 * Warmer than the rest of the app by the owner's choice (CLAUDE.md), and still without
 * pressure: an invitation, nothing more.
 */
internal object SupportText {
    const val TITLE = "Кофе для автора"
    const val BODY = "qWDTT Client бесплатный и делается по вечерам за чашкой кофе.\n" +
        "Если приложение пригодилось, можно налить автору ещё одну."
    const val ACTION = "Угостить кофе"
}

/** Coffee colours of the support card: cream and caramel by day, roast by night. */
internal object SupportColors {
    data class Set(val container: Color, val label: Color, val body: Color, val button: Color, val onButton: Color)

    val Day = Set(
        container = Color(0xFFFCE6BD),
        label = Color(0xFF8A5A12),
        body = Color(0xFF5E4120),
        button = Color(0xFFA86410),
        onButton = Color.White,
    )
    val Night = Set(
        container = Color(0xFF3D2F1F),
        label = Color(0xFFF2C27B),
        body = Color(0xFFE6D3BA),
        button = Color(0xFFF0B357),
        onButton = Color(0xFF2B1A05),
    )
}

/**
 * The support card at the end of the settings: the same section as the others (name in
 * small capitals, two lines, a button across the card), told apart only by its coffee
 * colours. «Угостить кофе» opens the support page in the browser; nothing else asks for it.
 */
@Composable
internal fun SupportCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    val c = if (isDarkSurface()) SupportColors.Night else SupportColors.Day
    Section(SupportText.TITLE, modifier, container = c.container, label = c.label) {
        Text(SupportText.BODY, style = MaterialTheme.typography.bodySmall, color = c.body)
        ArdttButton(
            text = SupportText.ACTION,
            icon = Icons.Outlined.LocalCafe,
            containerColor = c.button,
            contentColor = c.onButton,
            onClick = {
                haptics.perform(com.wdtt.client.ui.motion.Haptic.Click)
                runCatching { uriHandler.openUri(AboutLinks.DONATE) }
                    .onFailure { android.widget.Toast.makeText(context, "Не удалось открыть ссылку.", android.widget.Toast.LENGTH_SHORT).show() }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
