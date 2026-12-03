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

    @Test
    fun importsTailwindThemeMakerPresetAndBundleWithEdgeCases() {
        val bundleJson = """
            {
              "source": "https://tailwindthememaker.com/",
              "generator": "extract_themes.mjs",
              "themes": [
                {
                  "name": "Netflix",
                  "spec": { "name": "Netflix", "harmony": "monochromatic", "brand": "#e50914", "accent": "#ffffff", "vibe": "bold", "lightBg": "#141414" },
                  "tokens": {
                    "brand-default": "#e50914",
                    "brand-dark": "#c70000",
                    "brand-light": "#ff5740",
                    "brand-subtle": "rgb(229 9 20 / 0.1)",
                    "brand-foreground": "#ffffff",
                    "accent-default": "#ffffff",
                    "text-heading": "#ffffff",
                    "text-body": "#cccccc",
                    "text-muted": "#6a6868",
                    "text-link": "#e50914",
                    "bg-page": "#141414",
                    "bg-surface": "#1f1f1f",
                    "bg-elevated": "#2d2d2d",
                    "border-default": "rgba(255, 255, 255, 0.08)",
                    "border-subtle": "rgba(255, 255, 255, 0.04)",
                    "border-focus": "rgba(255, 255, 255, 0.3)",
                    "ring": "rgb(229 9 20 / 0.4)",
                    "gradient-brand": "linear-gradient(135deg, #c70000 0%, #ffffff 100%)",
                    "radius-md": "8px",
                    "radius-xl": "16px",
                    "spacing-4": "16px",
                    "selection-foreground": "inherit",
                    "skeleton": "#d7d4d4",
                    "vibe": "bold"
                  },
                  "darkTokens": {
                    "brand-default": "#e50914",
                    "brand-foreground": "#ffffff",
                    "accent-default": "#ffffff",
                    "bg-page": "#141414",
                    "bg-surface": "#1f1f1f",
                    "bg-elevated": "#2d2d2d",
                    "vibe": "bold"
                  }
                },
                {
                  "name": "Apple Premium",
                  "spec": { "name": "Apple Premium", "brand": "#1e1e24", "accent": "#ffffff", "vibe": "minimal" },
                  "tokens": {
                    "brand-default": "#000000",
                    "brand-foreground": "#ffffff",
                    "accent-default": "#ffffff",
                    "bg-page": "#ffffff",
                    "bg-surface": "#f5f5f7",
                    "bg-elevated": "#ffffff",
                    "text-heading": "#1d1d1f",
                    "text-link": "#0066cc",
                    "vibe": "minimal"
                  },
                  "darkTokens": {
                    "brand-default": "#ffffff",
                    "brand-foreground": "#000000",
                    "accent-default": "#ffffff",
                    "bg-page": "#000000",
                    "bg-surface": "#161617",
                    "bg-elevated": "#1d1d1f",
                    "vibe": "minimal"
                  }
                }
              ]
            }
        """.trimIndent()

        val bundleRes = ThemeTokenImporter.importThemeBundle(bundleJson)
        assertTrue(bundleRes is ThemeTokenImporter.BundleImportResult.Success)
        assertEquals(2, bundleRes.themes.size)

        val netflix = bundleRes.themes[0]
        assertEquals("Netflix", netflix.name)
        assertEquals(Color(0xFFE50914), netflix.lightColors.primary)
        // Monochrome accent (#ffffff) must not wash out secondary
        assertNotEquals(Color.White, netflix.lightColors.secondary)
        assertEquals(Color(0xFFE50914), netflix.lightColors.link)
        // Dark-first preset resolves isDark = true from bg luminance even in light mode
        val netflixLightSpec = LobbyThemeRegistry.resolveSpec(netflix, isDark = false)
        assertTrue(netflixLightSpec.isDark)
        // Overly bright light skeleton (#d7d4d4) on dark #2d2d2d card is guarded
        assertTrue(netflix.lightColors.skeleton != Color(0xFFD7D4D4))

        val appleByName = ThemeTokenImporter.importTheme(bundleJson, preferredName = "Apple Premium")
        assertTrue(appleByName is ThemeTokenImporter.ImportResult.Success)
        val apple = appleByName.theme
        // brand-default overrides spec.brand (#1e1e24)
        assertEquals(Color.Black, apple.lightColors.primary)
        assertEquals(Color.White, apple.darkColors.primary)
        assertEquals(Color(0xFF0066CC), apple.lightColors.link)

        val roundTripBundle = ThemeTokenImporter.deserializeCustomThemes(
            ThemeTokenImporter.serializeCustomThemes(listOf(netflix, apple))
        )
        assertEquals(Color(0xFF0066CC), roundTripBundle[1].lightColors.link)
    }
}
