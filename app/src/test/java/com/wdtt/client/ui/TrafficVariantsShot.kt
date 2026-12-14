package com.wdtt.client.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.ui.home.TrafficStyle
import com.wdtt.client.ui.home.drawTrafficGlyph
import com.wdtt.client.ui.home.levelColors
import com.wdtt.client.ui.theme.liteCard

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1100dp-h600dp-night-xhdpi")
class TrafficVariantsShot {
    @get:Rule val compose = createComposeRule()

    @Test fun variants() {
        compose.setContent {
            ArdttTheme(themeMode = "dark") {
                val scheme = MaterialTheme.colorScheme
                Column(Modifier.background(scheme.background).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Spacer(Modifier.width(84.dp))
                        for (label in listOf("t = 0", "1/6", "2/6", "3/6", "4/6", "5/6", "30% · 1/2", "0% · 1/2")) {
                            Box(Modifier.width(110.dp), contentAlignment = Alignment.Center) {
                                Text(label, color = scheme.onSurfaceVariant, fontSize = 12.sp)
                            }
                        }
                    }
                    for (style in TrafficStyle.values()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(style.name, Modifier.width(84.dp), color = scheme.onSurface, fontSize = 14.sp)
                            repeat(6) { Tile(style, 1f, it / 6f) }
                            Tile(style, .3f, .5f)
                            Tile(style, 0f, .5f)
                        }
                    }
                }
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/traffic_variants.png")
    }

    @Composable
    private fun Tile(style: TrafficStyle, activity: Float, time: Float) {
        val scheme = MaterialTheme.colorScheme
        val accent = levelColors(PowerLevel.Balanced).accent
        val idle = scheme.outline.copy(alpha = .55f)
        Column(
            Modifier.width(110.dp).liteCard(RoundedCornerShape(14.dp), scheme.surfaceVariant)
                .padding(vertical = 7.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text("Трафик", color = scheme.onSurfaceVariant, fontSize = 11.sp, lineHeight = 13.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Row {
                    for (down in listOf(true, false)) {
                        Canvas(Modifier.size(14.dp, 18.dp)) {
                            drawTrafficGlyph(style, down, accent, idle, activity, time)
                        }
                    }
                }
                Text("1,3 ГБ", color = scheme.onSurface, fontSize = 14.sp, lineHeight = 17.sp,
                    fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
