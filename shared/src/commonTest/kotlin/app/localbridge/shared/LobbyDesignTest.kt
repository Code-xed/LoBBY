package app.localbridge.shared

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.ui.graphics.Color
import app.localbridge.shared.design.AnimationMode
import app.localbridge.shared.design.LobbyMotion
import app.localbridge.shared.design.ObsidianDarkColors
import app.localbridge.shared.design.ObsidianLightColors
import app.localbridge.shared.design.ThemeMode
import app.localbridge.shared.design.tonal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class LobbyDesignTest {
    @Test
    fun motionSpecsRespectAnimationModes() {
        val full = LobbyMotion.forMode(AnimationMode.FULL)
        assertTrue(full.fastSpatial is SpringSpec<Float>)
        assertTrue(full.defaultEffects is SpringSpec<Float>)

        val reduced = LobbyMotion.forMode(AnimationMode.REDUCED)
        assertTrue(reduced.fastSpatial is SnapSpec<Float>)
        assertTrue(reduced.defaultSpatial is SnapSpec<Float>)
        assertTrue(reduced.defaultEffects is TweenSpec<Float>)

        val off = LobbyMotion.forMode(AnimationMode.OFF)
        assertTrue(off.fastSpatial is SnapSpec<Float>)
        assertTrue(off.slowSpatial is SnapSpec<Float>)
        assertTrue(off.fastEffects is SnapSpec<Float>)
        assertTrue(off.slowEffects is SnapSpec<Float>)
    }

    @Test
    fun themeSchemesAndTonalPairsAreDistinct() {
        assertNotEquals(ObsidianDarkColors.background, ObsidianLightColors.background)
        assertNotEquals(ObsidianDarkColors.surface, ObsidianLightColors.surface)
        assertEquals(3, ThemeMode.values().size)

        val darkPair = tonal(Color(0xFF5B7CFA), dark = true)
        val lightPair = tonal(Color(0xFF5B7CFA), dark = false)
        assertNotEquals(darkPair.container, darkPair.content)
        assertNotEquals(lightPair.container, lightPair.content)
        assertNotEquals(darkPair.container, lightPair.container)
    }
}
