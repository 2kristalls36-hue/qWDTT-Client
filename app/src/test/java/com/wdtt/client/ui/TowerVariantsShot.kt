package com.wdtt.client.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.ui.home.ToneColors
import com.wdtt.client.ui.home.TowerStyle
import com.wdtt.client.ui.home.drawTower
import com.wdtt.client.ui.home.levelColors
import com.wdtt.client.ui.theme.ArdttTheme
import com.wdtt.client.ui.theme.liteCardColor
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w450dp-h540dp-xxhdpi")
class TowerVariantsShot {
    @get:Rule val compose = createComposeRule()

    @Test fun variants() {
        compose.setContent {
            ArdttTheme(themeMode = "dark") {
                Column(Modifier.background(MaterialTheme.colorScheme.background)) {
                    val references = listOf(
                        Icons.Outlined.VpnKey, Icons.Outlined.FilterList, Icons.Outlined.Folder,
                        Icons.Outlined.Settings, Icons.Rounded.CellTower,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Label("Набор")
                        references.forEachIndexed { index, icon ->
                            ArdttTheme(themeMode = if (index < 3) "dark" else "light") {
                                val tone = when (index % 3) {
                                    0 -> ToneColors.Warn
                                    1 -> levelColors(PowerLevel.Balanced).accent
                                    else -> MaterialTheme.colorScheme.outline
                                }
                                Circle(tone) { Icon(icon, null, Modifier.size(36.dp), tint = tone) }
                            }
                        }
                    }
                    for (style in TowerStyle.entries) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Label(style.name)
                            for (theme in listOf("dark", "light")) {
                                ArdttTheme(themeMode = theme) {
                                    Badge(style, ToneColors.Warn)
                                    Badge(style, levelColors(PowerLevel.Balanced).accent)
                                    Badge(style, MaterialTheme.colorScheme.outline)
                                }
                            }
                            Badge(style, ToneColors.Warn, phase = 0.5f)
                        }
                    }
                }
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/tower_variants.png")
    }

    @Composable
    private fun Badge(style: TowerStyle, tone: Color, phase: Float = 0f) {
        Circle(tone) {
            Canvas(Modifier.size(36.dp)) { drawTower(style, tone, phase) }
        }
    }

    @Composable
    private fun Label(text: String) {
        Box(Modifier.size(64.dp, 54.dp), contentAlignment = Alignment.Center) {
            Text(text, color = MaterialTheme.colorScheme.onSurface)
        }
    }

    @Composable
    private fun Circle(tone: Color, content: @Composable () -> Unit) {
        val card = liteCardColor()
        Box(Modifier.size(54.dp).background(card), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(43.dp)
                    .background(tone.copy(alpha = 0.16f).compositeOver(card), CircleShape)
                    .border(1.dp, tone.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                content()
            }
        }
    }
}
