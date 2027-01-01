/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.ui.components

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.spotui.ui.theme.AppAccent
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NewYear2027ScreenshotTest {
    @get:Rule val rule = createComposeRule()

    @Before
    fun setupGraph() {
        com.music.spotui.di.Graph::class.java.getDeclaredField("app")
            .apply { isAccessible = true }
            .set(null, RuntimeEnvironment.getApplication())
    }

    @Test
    @Config(sdk = [35], qualifiers = "w412dp-h915dp-port-xxhdpi", application = Application::class)
    fun mobileSheet() {
        val sim = FireworkSim(AppAccent, seed = 2027L).apply { seedShow(steps = 22) }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            Box(
                contentAlignment = Alignment.BottomCenter,
                modifier = Modifier.fillMaxSize().background(Color(0xFF0A0A0A)),
            ) {
                Box(Modifier.clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))) {
                    NewYear2027SheetContent(
                        stars = 122,
                        downloads = 6110,
                        accent = AppAccent,
                        reduceMotion = false,
                        sim = sim,
                        timeSec = 1.25f,
                        animateNumbers = false,
                        onDismiss = {},
                    )
                }
            }
        }
        rule.mainClock.advanceTimeBy(300)
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/ny2027-mobile.png")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = Application::class)
    fun tvDialog() {
        val sim = FireworkSim(AppAccent, seed = 2027L).apply { seedShow(steps = 22) }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val inputMode = LocalInputModeManager.current
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                inputMode.requestInputMode(InputMode.Keyboard)
                runCatching { focus.requestFocus() }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0C0C0C))
                    .padding(horizontal = 48.dp, vertical = 36.dp),
            ) {
                NewYear2027TvContent(
                    stars = 122,
                    downloads = 6110,
                    accent = AppAccent,
                    reduceMotion = false,
                    sim = sim,
                    timeSec = 1.25f,
                    animateNumbers = false,
                    ctaFocus = focus,
                    onDismiss = {},
                )
            }
        }
        rule.mainClock.advanceTimeBy(400)
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/ny2027-tv.png")
    }
}
