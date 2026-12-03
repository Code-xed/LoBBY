package app.localbridge.shared

import androidx.compose.ui.graphics.Color
import app.localbridge.shared.design.AnimationMode
import app.localbridge.shared.design.LobbyDesignFamily
import app.localbridge.shared.design.LobbyDockStyle
import app.localbridge.shared.design.LobbyMotion
import app.localbridge.shared.design.LobbyProgressStyle
import app.localbridge.shared.design.LobbySwitchStyle
import app.localbridge.shared.design.LobbyThemeRegistry
import app.localbridge.shared.design.presets.LobbyBuiltInThemes
import app.localbridge.shared.design.tokens.ColorTokenParser
import app.localbridge.shared.design.tokens.ThemeTokenImporter
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ThemeTokenEngineTest {
    @Test
    fun parsesMultiFormatCssAndW3cColorTokens() {
        assertEquals(Color(0xFF336699), ColorTokenParser.parseColorOrNull("#369"))
        assertEquals(Color(0xFF0A84FF), ColorTokenParser.parseColorOrNull("#0A84FF"))

        val rgb = ColorTokenParser.parseColorOrNull("rgb(15 118 110)")
        assertNotNull(rgb)
        assertTrue(abs(rgb.red - 15f / 255f) < 0.01f)

        val hslTriplet = ColorTokenParser.parseColorOrNull("217 91% 60%")
        assertNotNull(hslTriplet)
        assertTrue(hslTriplet.blue > hslTriplet.red)

        val oklch = ColorTokenParser.parseColorOrNull("oklch(0.65 0.20 155)")
        assertNotNull(oklch)
        assertTrue(oklch.green > oklch.red)

        assertEquals(12f, ColorTokenParser.parseDimensionDpOrNull("0.75rem"))
        assertEquals(16f, ColorTokenParser.parseDimensionDpOrNull("16px"))
        assertEquals(150, ColorTokenParser.parseDurationMsOrNull("0.15s"))
        assertEquals(600, ColorTokenParser.parseFontWeightOrNull("semibold"))
    }

    @Test
    fun builtInPresetsChangeStructureMotionAndRenderers() {
        val m3 = LobbyBuiltInThemes.Material3
        val glass = LobbyBuiltInThemes.AppleGlass
        val fluent = LobbyBuiltInThemes.FluentUi

        assertNotEquals(m3.shapes.cardRadiusDp, fluent.shapes.cardRadiusDp)
        assertNotEquals(m3.shapes.buttonRadiusDp, fluent.shapes.buttonRadiusDp)
        assertTrue(glass.surfaces.translucentSurfaces)
        assertTrue(fluent.borders.cardStrokeDp > 0f)

        assertEquals(LobbySwitchStyle.MATERIAL, m3.components.switchStyle)
        assertEquals(LobbySwitchStyle.CUPERTINO, glass.components.switchStyle)
        assertEquals(LobbySwitchStyle.FLUENT, fluent.components.switchStyle)

        assertEquals(LobbyProgressStyle.FLUENT, fluent.components.progressStyle)
        assertEquals(LobbyDockStyle.FLUENT_DOCK, fluent.components.dockStyle)

        assertEquals(LobbyBuiltInThemes.ID_MATERIAL_3, LobbyBuiltInThemes.migrateLegacyId("OBSIDIAN"))
        assertEquals(LobbyBuiltInThemes.ID_APPLE_GLASS, LobbyBuiltInThemes.migrateLegacyId("IOS_GLASS"))

        val fluentSpec = LobbyThemeRegistry.resolveSpec(fluent, isDark = true)
        assertEquals(LobbySwitchStyle.FLUENT, fluentSpec.switchStyle)
        val fluentMotion = LobbyMotion.forDefinition(fluent, AnimationMode.FULL)
        assertNotNull(fluentMotion.fastSpatial)
    }

    @Test
    fun importsTailwindThemeMakerCssAndW3cDesignTokensJson() {
        val cssExport = """
            :root {
              --background: #ffffff;
              --foreground: #09090b;
              --card: #f4f4f5;
              --primary: oklch(0.55 0.22 260);
              --radius: 0.375rem;
            }
            .dark {
              --background: #09090b;
              --foreground: #fafafa;
              --card: #18181b;
              --primary: oklch(0.72 0.18 250);
              --radius: 0.375rem;
            }
        """.trimIndent()

        val cssRes = ThemeTokenImporter.importTheme(cssExport, preferredName = "Zinc Fluent")
        assertTrue(cssRes is ThemeTokenImporter.ImportResult.Success)
        assertEquals("Zinc Fluent", cssRes.theme.name)
        // 0.375rem == 6dp -> inferred Fluent-like small corner radius
        assertEquals(LobbyDesignFamily.FLUENT_UI, cssRes.theme.family)
        assertTrue(cssRes.theme.shapes.buttonRadiusDp <= 8f)

        val w3cJson = """
            {
              "name": "Emerald Token",
              "color": {
                "brand": { "${'$'}type": "color", "${'$'}value": "#10B981" }
              },
              "light": {
                "background": { "${'$'}type": "color", "${'$'}value": "#F8FAFC" },
                "foreground": { "${'$'}type": "color", "${'$'}value": "#0F172A" },
                "primary": { "${'$'}type": "color", "${'$'}value": "{color.brand}" }
              },
              "dark": {
                "background": { "${'$'}type": "color", "${'$'}value": "#06100D" },
                "foreground": { "${'$'}type": "color", "${'$'}value": "#ECFDF5" },
                "primary": { "${'$'}type": "color", "${'$'}value": "{color.brand}" }
              },
              "radius": {
                "base": { "${'$'}type": "dimension", "${'$'}value": "16px" }
              }
            }
        """.trimIndent()

        val w3cRes = ThemeTokenImporter.importTheme(w3cJson)
        assertTrue(w3cRes is ThemeTokenImporter.ImportResult.Success)
        assertEquals("Emerald Token", w3cRes.theme.name)
        assertEquals(Color(0xFF10B981), w3cRes.theme.darkColors.primary)

        val roundTrip = ThemeTokenImporter.deserializeCustomThemes(
            ThemeTokenImporter.serializeCustomThemes(listOf(cssRes.theme, w3cRes.theme))
        )
        assertEquals(2, roundTrip.size)
        assertEquals(w3cRes.theme.name, roundTrip[1].name)
        assertEquals(w3cRes.theme.darkColors.primary, roundTrip[1].darkColors.primary)
    }
}
