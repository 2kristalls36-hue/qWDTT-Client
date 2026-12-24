package com.wdtt.client.ui.home

import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wdtt.client.BuildConfig
import com.wdtt.client.ui.theme.Brand
import com.wdtt.client.ui.theme.NEON_FLOW_MS
import com.wdtt.client.ui.theme.drawFlowingNeon
import com.wdtt.client.ui.theme.BrandWordmark

/** Where the app's source code, the project it is built on and its licence are. */
internal object AboutLinks {
    const val SOURCE = "https://github.com/2kristalls36-hue/qWDTT-Client"
    const val QWDTT = "https://github.com/SpaceNeuroX/proxy-turn-vk-android"
    const val LICENCE = "https://github.com/2kristalls36-hue/qWDTT-Client/blob/main/LICENSE"
    /** The page of voluntary support (CloudTips); empty — the «Поддержка» section is not shown. */
    const val DONATE = "https://pay.cloudtips.ru/p/7edaf342"
}

/**
 * «О приложении», opened by a long press on the logo of the main screen: a card in the
 * middle of the screen with the banner of the brand, the version,
 * what the app is for and links to its source code, to qWDTT it is built on and to its
 * licence. It comes in with a short rise and goes with a tap beside it or «Назад».
 */
@Composable
fun AboutDialog(onDismiss: () -> Unit, onWhatsNew: (() -> Unit)? = null) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    val scheme = MaterialTheme.colorScheme
    val open: (String) -> Unit = { url ->
        haptics.perform(com.wdtt.client.ui.motion.Haptic.Click)
        runCatching { uriHandler.openUri(url) }
            .onFailure { Toast.makeText(context, "Не удалось открыть ссылку.", Toast.LENGTH_SHORT).show() }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        val rise by animateFloatAsState(
            if (shown) 1f else 0f,
            spring(dampingRatio = 0.82f, stiffness = 420f),
            label = "about",
        )
        Column(
            Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = rise.coerceIn(0f, 1f)
                    val s = 0.94f + 0.06f * rise
                    scaleX = s
                    scaleY = s
                    translationY = (1f - rise) * 16.dp.toPx()
                }
                .clip(RoundedCornerShape(28.dp))
                .background(scheme.surface)
                // With a large font on a short screen the card scrolls instead of being cut.
                .verticalScroll(rememberScrollState())
                .semantics { paneTitle = "О приложении" },
        ) {
            AboutHeader()
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    "Версия ${BuildConfig.VERSION_NAME}",
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(scheme.surfaceVariant)
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.onSurfaceVariant,
                )
                Text(
                    "Приложение для подключения к серверу qWDTT по подписке.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(scheme.surfaceVariant),
                ) {
                    if (onWhatsNew != null) {
                        // Inside the app: no «opens outside» mark.
                        AboutLink(Icons.Outlined.NewReleases, "Что нового", "Изменения в версии ${BuildConfig.VERSION_NAME}", external = false) {
                            haptics.perform(com.wdtt.client.ui.motion.Haptic.Click)
                            onWhatsNew()
                        }
                        AboutDivider()
                    }
                    AboutLink(Icons.Outlined.Code, "Исходный код", "2kristalls36-hue/qWDTT-Client") { open(AboutLinks.SOURCE) }
                    AboutDivider()
                    AboutLink(Icons.Outlined.Handshake, "Основано на qWDTT", "SpaceNeuroX/proxy-turn-vk-android") { open(AboutLinks.QWDTT) }
                    AboutDivider()
                    AboutLink(Icons.Outlined.Gavel, "Лицензия", "GNU GPL v3") { open(AboutLinks.LICENCE) }
                    if (AboutLinks.DONATE.isNotBlank()) {
                        AboutDivider()
                        AboutLink(Icons.Outlined.LocalCafe, SupportText.TITLE, "pay.cloudtips.ru") { open(AboutLinks.DONATE) }
                    }
                }
            }
        }
    }
}

/**
 * The head of the card: the banner of the brand, the white logo and the motto over living
 * neon lines. In the simple mode it stays as it was, the logo on the neon of the icon.
 */
@Composable
internal fun AboutHeader() {
    val simple = com.wdtt.client.ui.LocalSimpleMode.current
    Box(
        Modifier
            .fillMaxWidth()
            .then(if (simple) Modifier.height(148.dp).flowingNeon() else Modifier.neonLines())
            .testTag(ABOUT_NEON_TAG),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            if (simple) Modifier.align(Alignment.Center) else Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 76.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BrandWordmark(
                Modifier
                    .size(width = (64f * Brand.LOGO_WIDTH / Brand.LOGO_HEIGHT).dp, height = 64.dp)
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(Brand.White, blendMode = BlendMode.SrcIn)
                    }
                    .semantics { contentDescription = "qWDTT Client" },
            )
            if (!simple) {
                Text(
                    ABOUT_MOTTO,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Brand.White,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

internal const val ABOUT_MOTTO = "Подключение в одно касание"

/** One link: its sign in a round plate, what it is, where it leads, the «opens outside» mark. */
@Composable
private fun AboutLink(icon: ImageVector, title: String, address: String, external: Boolean = true, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = if (external) "Открыть ссылку" else "Открыть", onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(com.wdtt.client.ui.theme.mainColor().copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = com.wdtt.client.ui.theme.mainColor(), modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = scheme.onSurface)
            Text(
                address,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                // A long address breaks at a slash instead of losing its end.
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (external) {
            Icon(
                Icons.AutoMirrored.Outlined.OpenInNew,
                contentDescription = null,
                tint = scheme.outline,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun AboutDivider() {
    HorizontalDivider(
        Modifier.padding(start = 62.dp),
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f),
    )
}

internal const val ABOUT_NEON_TAG = "about_neon"

/**
 * The neon of the app icon (#B026FF → #3D5AFE → #FF2BD6), flowing slowly: the colours
 * drift along a diagonal that sways a little, and two soft lights wander over it, one
 * white, one pink. A whole turn takes [NEON_FLOW_MS]; with animations off in the system
 * it stands still, as on the icon.
 */
@Composable
internal fun Modifier.flowingNeon(): Modifier {
    val context = LocalContext.current
    val moving = remember {
        android.provider.Settings.Global.getFloat(
            context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
        ) > 0f
    }
    val phase = if (moving) {
        androidx.compose.animation.core.rememberInfiniteTransition(label = "neon").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween(NEON_FLOW_MS, easing = androidx.compose.animation.core.LinearEasing),
            ),
            label = "flow",
        )
    } else {
        remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    }
    return drawBehind { drawFlowingNeon(phase.value) }
}

/** The living lines of the banner ([com.wdtt.client.ui.theme.NeonLines]); still with animations off or in battery saver. */
@Composable
internal fun Modifier.neonLines(): Modifier {
    val moving = !reducedMotion() && !com.wdtt.client.ui.motion.powerSaveOn()
    val lines = remember { com.wdtt.client.ui.theme.NeonLines() }
    val phase = if (moving) {
        androidx.compose.animation.core.rememberInfiniteTransition(label = "lines").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween(
                    com.wdtt.client.ui.theme.NEON_LINES_MS, easing = androidx.compose.animation.core.LinearEasing,
                ),
            ),
            label = "fly",
        )
    } else {
        null
    }
    return drawBehind { with(lines) { draw(phase?.value ?: 0f, if (phase == null) 0f else 1f) } }
}
