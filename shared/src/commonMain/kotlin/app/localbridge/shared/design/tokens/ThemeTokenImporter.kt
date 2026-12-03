package app.localbridge.shared.design.tokens

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import app.localbridge.shared.design.LobbyBorderTokens
import app.localbridge.shared.design.LobbyChipStyle
import app.localbridge.shared.design.LobbyColorTokens
import app.localbridge.shared.design.LobbyComponentTokens
import app.localbridge.shared.design.LobbyDesignFamily
import app.localbridge.shared.design.LobbyDimensionTokens
import app.localbridge.shared.design.LobbyDockStyle
import app.localbridge.shared.design.LobbyFontChoice
import app.localbridge.shared.design.LobbyInputStyle
import app.localbridge.shared.design.LobbyMotionTokens
import app.localbridge.shared.design.LobbyProgressStyle
import app.localbridge.shared.design.LobbyShadowTokens
import app.localbridge.shared.design.LobbyShapeTokens
import app.localbridge.shared.design.LobbySliderStyle
import app.localbridge.shared.design.LobbySpinnerStyle
import app.localbridge.shared.design.LobbySurfaceTokens
import app.localbridge.shared.design.LobbySwitchStyle
import app.localbridge.shared.design.LobbyThemeDefinition
import app.localbridge.shared.design.LobbyTypographyTokens
import app.localbridge.shared.design.presets.LobbyBuiltInThemes
import app.localbridge.shared.design.scaledFromBase

/**
 * Imports and exports universal design token payloads compatible with:
 * 1. **TailwindThemeMaker** CSS (`:root { ... } .dark { ... }` / `@theme`) and JSON exports
 * 2. **W3C Design Tokens JSON (DTCG)** (`$value`, `$type`, aliases `{group.token}`)
 *
 * New themes can be loaded completely dynamically at runtime and persisted across sessions
 * without modifying any Kotlin component code.
 */
object ThemeTokenImporter {
    sealed class ImportResult {
        data class Success(val theme: LobbyThemeDefinition) : ImportResult()
        data class Failure(val reason: String) : ImportResult()
    }

    /**
     * Auto-detects TailwindThemeMaker CSS vs W3C Design Tokens JSON vs TailwindThemeMaker JSON
     * and converts the payload into a complete [LobbyThemeDefinition].
     */
    fun importTheme(
        rawInput: String,
        preferredName: String? = null,
        baseFamily: LobbyDesignFamily = LobbyDesignFamily.MATERIAL_3
    ): ImportResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ImportResult.Failure("Paste W3C JSON or TailwindThemeMaker CSS/JSON first.")

        if (trimmed.startsWith("{")) {
            val root = KmpJsonParser.parseOrNull(trimmed) as? KmpJsonElement.JsonObject
                ?: return ImportResult.Failure("Invalid JSON syntax.")
            return importFromJsonObject(root, preferredName, baseFamily)
        }
        return importFromCss(trimmed, preferredName, baseFamily)
    }

    private fun importFromCss(
        css: String,
        preferredName: String?,
        baseFamily: LobbyDesignFamily
    ): ImportResult {
        val lightVars = linkedMapOf<String, String>()
        val darkVars = linkedMapOf<String, String>()

        val blockRegex = Regex("""([^{}]+)\{([^{}]*)\}""")
        var matchedAnyBlock = false
        for (m in blockRegex.findAll(css)) {
            val selector = m.groupValues[1].trim().lowercase()
            val body = m.groupValues[2]
            val target = when {
                selector.contains(".dark") || selector.contains("data-theme='dark'") || selector.contains("data-theme=\"dark\"") -> darkVars
                selector.contains(":root") || selector.contains("@theme") || selector.contains("data-theme='light'") || selector.contains("data-theme=\"light\"") -> lightVars
                else -> lightVars
            }
            parseCssDeclarations(body, target)
            matchedAnyBlock = true
        }

        if (!matchedAnyBlock) {
            // Allow pasting raw CSS var lines (`--primary: ...; --radius: 0.5rem;`)
            parseCssDeclarations(css, darkVars)
        }

        if (lightVars.isEmpty() && darkVars.isEmpty()) {
            return ImportResult.Failure("No CSS variables (e.g. --background, --primary, --radius) found.")
        }

        val resolvedLightRaw = if (lightVars.isNotEmpty()) lightVars else darkVars
        val resolvedDarkRaw = if (darkVars.isNotEmpty()) darkVars else lightVars

        val basePreset = LobbyBuiltInThemes.byFamily(baseFamily)
        val mergedMeta = resolvedLightRaw + resolvedDarkRaw
        val inferredFamily = inferFamilyFromVars(mergedMeta, baseFamily)
        val template = LobbyBuiltInThemes.byFamily(inferredFamily)

        val lightColors = buildColorTokens(resolvedLightRaw, template.lightColors, isDark = false)
        val darkColors = buildColorTokens(resolvedDarkRaw, template.darkColors, isDark = true)
        val shapes = applyStructuralShapeTokens(mergedMeta, template.shapes)
        val borders = applyBorderTokens(mergedMeta, template.borders)
        val surfaces = applySurfaceTokens(mergedMeta, template.surfaces)
        val shadows = applyShadowTokens(mergedMeta, template.shadows)
        val dimensions = applyDimensionTokens(mergedMeta, template.dimensions)
        val typography = applyTypographyTokens(mergedMeta, template.typography)
        val motion = applyMotionTokens(mergedMeta, template.motion)
        val components = applyComponentTokens(mergedMeta, template.components)

        val title = preferredName?.trim()?.takeIf { it.isNotEmpty() }
            ?: mergedMeta["theme-name"]?.takeIf { it.isNotBlank() }
            ?: "Imported ${template.name}"
        return ImportResult.Success(
            LobbyThemeDefinition(
                id = slugId(title),
                name = title,
                subtitle = "TailwindThemeMaker CSS · ${inferredFamily.title}",
                family = inferredFamily,
                lightColors = lightColors,
                darkColors = darkColors,
                shapes = shapes,
                borders = borders,
                surfaces = surfaces,
                shadows = shadows,
                dimensions = dimensions,
                typography = typography,
                motion = motion,
                components = components,
                sourceFormat = "tailwind-theme-maker-css"
            )
        )
    }

    private fun importFromJsonObject(
        root: KmpJsonElement.JsonObject,
        preferredName: String?,
        baseFamily: LobbyDesignFamily
    ): ImportResult {
        val rawName = preferredName?.trim()?.takeIf { it.isNotEmpty() }
            ?: root.asString("name")
            ?: root.asString("title")
            ?: root.asString("\$name")

        // Support nested modes: { light: {...}, dark: {...} } OR { cssVars: { light: {...}, dark: {...} } }
        // OR { lightColors: {...}, darkColors: {...} } OR W3C Design Tokens JSON tree
        val cssVarsObj = root.asObject("cssVars") ?: root
        val lightNode = cssVarsObj.asObject("light") ?: root.asObject("lightColors")
        val darkNode = cssVarsObj.asObject("dark") ?: root.asObject("darkColors")

        val flatAll = linkedMapOf<String, String>()
        flattenTokens("", root, flatAll)
        resolveAliases(flatAll)

        val lightFlat = linkedMapOf<String, String>()
        val darkFlat = linkedMapOf<String, String>()
        if (lightNode != null) {
            flattenTokens("", lightNode, lightFlat)
            resolveAliases(lightFlat, flatAll)
        }
        if (darkNode != null) {
            flattenTokens("", darkNode, darkFlat)
            resolveAliases(darkFlat, flatAll)
        }

        // Handle TailwindThemeMaker `theme` sub-keys or W3C tokens without separate light/dark objects
        val sharedWithoutModes = flatAll.filterKeys {
            !it.startsWith("light.") && !it.startsWith("dark.") &&
                !it.startsWith("cssvars.light.") && !it.startsWith("cssvars.dark.")
        }

        if (lightFlat.isEmpty() && darkFlat.isEmpty() && sharedWithoutModes.isEmpty()) {
            return ImportResult.Failure("No recognizable design tokens found in JSON.")
        }

        val effectiveLight = (sharedWithoutModes + lightFlat).toMutableMap()
        val effectiveDark = (sharedWithoutModes + darkFlat).toMutableMap()
        val mergedAll = sharedWithoutModes + lightFlat + darkFlat

        val inferredFamily = inferFamilyFromVars(mergedAll, baseFamily)
        val template = LobbyBuiltInThemes.byFamily(inferredFamily)

        // Detect single-mode W3C token export and auto-adapt colors cleanly
        val lightBgSample = findColor(effectiveLight, "background", "color.background", "canvas")
        val hasExplicitModes = lightNode != null || darkNode != null
        val isSingleLightExport = !hasExplicitModes && (lightBgSample?.luminance() ?: 0f) > 0.5f
        val isSingleDarkExport = !hasExplicitModes && lightBgSample != null && lightBgSample.luminance() <= 0.5f

        val lightColors = if (isSingleDarkExport) {
            // Preserve primary/secondary/accent from imported dark export cleanly onto light template
            buildAccentAdaptedLight(effectiveDark, template.lightColors)
        } else {
            buildColorTokens(effectiveLight, template.lightColors, isDark = false)
        }

        val darkColors = if (isSingleLightExport) {
            buildAccentAdaptedDark(effectiveLight, template.darkColors)
        } else {
            buildColorTokens(effectiveDark, template.darkColors, isDark = true)
        }

        val hasDtcgMarkers = containsW3cMarker(root)
        val sourceFormat = if (hasDtcgMarkers) "w3c-dtcg-json" else "tailwind-theme-maker-json"
        val title = rawName ?: if (hasDtcgMarkers) "W3C Token Theme" else "TailwindThemeMaker Theme"

        return ImportResult.Success(
            LobbyThemeDefinition(
                id = slugId(title),
                name = title,
                subtitle = if (hasDtcgMarkers) "W3C Design Tokens · ${inferredFamily.title}" else "TailwindThemeMaker · ${inferredFamily.title}",
                family = inferredFamily,
                lightColors = lightColors,
                darkColors = darkColors,
                shapes = applyStructuralShapeTokens(mergedAll, template.shapes),
                borders = applyBorderTokens(mergedAll, template.borders),
                surfaces = applySurfaceTokens(mergedAll, template.surfaces),
                shadows = applyShadowTokens(mergedAll, template.shadows),
                dimensions = applyDimensionTokens(mergedAll, template.dimensions),
                typography = applyTypographyTokens(mergedAll, template.typography),
                motion = applyMotionTokens(mergedAll, template.motion),
                components = applyComponentTokens(mergedAll, template.components),
                sourceFormat = sourceFormat
            )
        )
    }

    /** Exports any [LobbyThemeDefinition] into standards-compliant W3C Design Tokens JSON. */
    fun exportToW3cJson(theme: LobbyThemeDefinition): String {
        fun colorObj(c: Color): String = """{"${'$'}type":"color","${'$'}value":"${ColorTokenParser.toHex(c)}"}"""
        fun dimObj(dp: Float): String = """{"${'$'}type":"dimension","${'$'}value":"${dp}dp"}"""
        fun numObj(v: Float): String = """{"${'$'}type":"number","${'$'}value":$v}"""
        fun strObj(type: String, v: String): String = """{"${'$'}type":"$type","${'$'}value":${KmpJsonParser.escapeString(v)}}"""

        fun modeBlock(c: LobbyColorTokens): String = buildString {
            append("{")
            append("\"background\":${colorObj(c.background)},")
            append("\"foreground\":${colorObj(c.onBackground)},")
            append("\"card\":${colorObj(c.surfaceContainer)},")
            append("\"card-foreground\":${colorObj(c.onSurface)},")
            append("\"popover\":${colorObj(c.surfaceContainerHigh)},")
            append("\"popover-foreground\":${colorObj(c.onSurface)},")
            append("\"primary\":${colorObj(c.primary)},")
            append("\"primary-foreground\":${colorObj(c.onPrimary)},")
            append("\"primary-container\":${colorObj(c.primaryContainer)},")
            append("\"secondary\":${colorObj(c.secondary)},")
            append("\"secondary-foreground\":${colorObj(c.onSecondary)},")
            append("\"tertiary\":${colorObj(c.tertiary)},")
            append("\"muted\":${colorObj(c.surfaceVariant)},")
            append("\"muted-foreground\":${colorObj(c.onSurfaceVariant)},")
            append("\"accent\":${colorObj(c.tertiary)},")
            append("\"accent-foreground\":${colorObj(c.onTertiary)},")
            append("\"destructive\":${colorObj(c.error)},")
            append("\"destructive-foreground\":${colorObj(c.onError)},")
            append("\"border\":${colorObj(c.outline)},")
            append("\"input\":${colorObj(c.outline)},")
            append("\"ring\":${colorObj(c.primary)}")
            append("}")
        }

        val s = theme.shapes
        val b = theme.borders
        val sf = theme.surfaces
        val d = theme.dimensions
        val sh = theme.shadows
        val t = theme.typography
        val m = theme.motion
        val cp = theme.components

        return buildString {
            append("{\n")
            append("  \"name\": ${KmpJsonParser.escapeString(theme.name)},\n")
            append("  \"designFamily\": ${KmpJsonParser.escapeString(theme.family.name)},\n")
            append("  \"light\": ${modeBlock(theme.lightColors)},\n")
            append("  \"dark\": ${modeBlock(theme.darkColors)},\n")
            append("  \"radius\": {\n")
            append("    \"base\": ${dimObj(s.mediumDp)},\n")
            append("    \"button\": ${dimObj(s.buttonRadiusDp)},\n")
            append("    \"card\": ${dimObj(s.cardRadiusDp)},\n")
            append("    \"input\": ${dimObj(s.inputRadiusDp)},\n")
            append("    \"dialog\": ${dimObj(s.dialogRadiusDp)},\n")
            append("    \"sheet\": ${dimObj(s.sheetTopRadiusDp)},\n")
            append("    \"dock\": ${dimObj(s.dockRadiusDp)}\n")
            append("  },\n")
            append("  \"border\": {\n")
            append("    \"cardWidth\": ${dimObj(b.cardStrokeDp)},\n")
            append("    \"inputWidth\": ${dimObj(b.inputStrokeDp)},\n")
            append("    \"specularTopAlpha\": ${numObj(b.specularTopAlpha)}\n")
            append("  },\n")
            append("  \"surface\": {\n")
            append("    \"translucent\": {\"${'$'}type\":\"boolean\",\"${'$'}value\":${sf.translucentSurfaces}},\n")
            append("    \"cardAlpha\": ${numObj(sf.cardFillAlpha)},\n")
            append("    \"dockAlpha\": ${numObj(sf.dockFillAlpha)},\n")
            append("    \"ambientGlow\": {\"${'$'}type\":\"boolean\",\"${'$'}value\":${sf.ambientBackdropGlow}}\n")
            append("  },\n")
            append("  \"shadow\": {\n")
            append("    \"cardElevation\": ${dimObj(sh.cardElevationDp)},\n")
            append("    \"dockElevation\": ${dimObj(sh.dockElevationDp)},\n")
            append("    \"dialogElevation\": ${dimObj(sh.dialogElevationDp)}\n")
            append("  },\n")
            append("  \"dimension\": {\n")
            append("    \"buttonHeight\": ${dimObj(d.primaryButtonHeightDp)},\n")
            append("    \"inputHeight\": ${dimObj(d.inputMinHeightDp)},\n")
            append("    \"progressHeight\": ${dimObj(d.progressHeightDp)},\n")
            append("    \"dockCenterLift\": ${dimObj(d.dockCenterLiftDp)}\n")
            append("  },\n")
            append("  \"typography\": {\n")
            append("    \"fontChoice\": ${strObj("fontFamily", t.fontChoice.name)},\n")
            append("    \"scale\": ${numObj(t.scaleFactor)},\n")
            append("    \"headingWeight\": {\"${'$'}type\":\"fontWeight\",\"${'$'}value\":${t.headingBoldness}}\n")
            append("  },\n")
            append("  \"motion\": {\n")
            append("    \"spatialDamping\": ${numObj(m.spatialDamping)},\n")
            append("    \"spatialStiffness\": ${numObj(m.spatialStiffness)},\n")
            append("    \"effectDurationMs\": ${numObj(m.effectDurationMs.toFloat())},\n")
            append("    \"pressScale\": ${numObj(m.pressScale)}\n")
            append("  },\n")
            append("  \"component\": {\n")
            append("    \"switchStyle\": ${strObj("string", cp.switchStyle.name)},\n")
            append("    \"progressStyle\": ${strObj("string", cp.progressStyle.name)},\n")
            append("    \"spinnerStyle\": ${strObj("string", cp.spinnerStyle.name)},\n")
            append("    \"dockStyle\": ${strObj("string", cp.dockStyle.name)},\n")
            append("    \"inputStyle\": ${strObj("string", cp.inputStyle.name)},\n")
            append("    \"sliderStyle\": ${strObj("string", cp.sliderStyle.name)},\n")
            append("    \"chipStyle\": ${strObj("string", cp.chipStyle.name)}\n")
            append("  }\n")
            append("}")
        }
    }

    /** Serializes custom imported themes to a compact JSON array for SharedPreferences persistence. */
    fun serializeCustomThemes(themes: List<LobbyThemeDefinition>): String {
        return themes.joinToString(prefix = "[", postfix = "]", separator = ",") { exportToW3cJson(it) }
    }

    fun deserializeCustomThemes(raw: String?): List<LobbyThemeDefinition> {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = KmpJsonParser.parseOrNull(raw) as? KmpJsonElement.JsonArray ?: return emptyList()
        return arr.items.mapNotNull { item ->
            val obj = item as? KmpJsonElement.JsonObject ?: return@mapNotNull null
            (importFromJsonObject(obj, obj.asString("name"), LobbyDesignFamily.MATERIAL_3) as? ImportResult.Success)?.theme
        }
    }

    private fun parseCssDeclarations(body: String, out: MutableMap<String, String>) {
        // Strip comments /* ... */
        val noComments = body.replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        for (decl in noComments.split(';')) {
            val idx = decl.indexOf(':')
            if (idx <= 0) continue
            val rawKey = decl.substring(0, idx).trim().lowercase().removePrefix("--")
            val rawVal = decl.substring(idx + 1).trim()
            if (rawKey.isNotEmpty() && rawVal.isNotEmpty()) {
                out[rawKey] = rawVal
            }
        }
    }

    private fun containsW3cMarker(obj: KmpJsonElement.JsonObject): Boolean {
        for ((k, v) in obj.fields) {
            if (k == "\$value" || k == "\$type") return true
            if (v is KmpJsonElement.JsonObject && containsW3cMarker(v)) return true
        }
        return false
    }

    private fun flattenTokens(prefix: String, obj: KmpJsonElement.JsonObject, out: MutableMap<String, String>) {
        // Check if this node itself is a W3C token leaf `{ "$value": ... }`
        val dtcgValue = obj["\$value"]
        if (dtcgValue != null) {
            val scalar = elementAsScalar(dtcgValue)
            if (scalar != null && prefix.isNotEmpty()) {
                out[prefix.lowercase()] = scalar
            }
            return
        }
        for ((k, v) in obj.fields) {
            if (k.startsWith("$")) continue
            val cleanKey = k.lowercase().removePrefix("--")
            val nextPath = if (prefix.isEmpty()) cleanKey else "$prefix.$cleanKey"
            when (v) {
                is KmpJsonElement.JsonObject -> flattenTokens(nextPath, v, out)
                else -> elementAsScalar(v)?.let { out[nextPath] = it }
            }
        }
    }

    private fun elementAsScalar(el: KmpJsonElement): String? = when (el) {
        is KmpJsonElement.JsonString -> el.value
        is KmpJsonElement.JsonNumber -> el.value.toString().removeSuffix(".0")
        is KmpJsonElement.JsonBool -> el.value.toString()
        is KmpJsonElement.JsonArray -> el.items.mapNotNull(::elementAsScalar).joinToString(",")
        else -> null
    }

    private fun resolveAliases(target: MutableMap<String, String>, fallbackScope: Map<String, String> = target) {
        val aliasRegex = Regex("""^\{([^}]+)\}$""")
        repeat(4) {
            var changed = false
            for ((k, v) in target.entries.toList()) {
                val m = aliasRegex.matchEntire(v.trim()) ?: continue
                val refKey = m.groupValues[1].lowercase().removePrefix("--")
                val resolved = target[refKey] ?: fallbackScope[refKey]
                if (resolved != null && resolved != v) {
                    target[k] = resolved
                    changed = true
                }
            }
            if (!changed) return
        }
    }

    private fun findValue(tokens: Map<String, String>, vararg keys: String): String? {
        for (k in keys) {
            tokens[k]?.let { return it }
            tokens[k.replace('-', '.')]?.let { return it }
        }
        // Fallback suffix match (e.g. "color.primary" or "colors.primary")
        for (k in keys) {
            val match = tokens.entries.firstOrNull { (ek, _) -> ek.endsWith(".$k") || ek == k }
            if (match != null) return match.value
        }
        return null
    }

    private fun findColor(tokens: Map<String, String>, vararg keys: String): Color? =
        findValue(tokens, *keys)?.let { ColorTokenParser.parseColorOrNull(it) }

    private fun buildColorTokens(
        tokens: Map<String, String>,
        fallback: LobbyColorTokens,
        isDark: Boolean
    ): LobbyColorTokens {
        val background = findColor(tokens, "background", "color.background", "canvas") ?: fallback.background
        val onBackground = findColor(tokens, "foreground", "on-background", "color.foreground", "ink") ?: fallback.onBackground
        val card = findColor(tokens, "card", "color.card", "panel") ?: fallback.surfaceContainer
        val cardFg = findColor(tokens, "card-foreground", "on-surface", "color.card-foreground") ?: onBackground
        val popover = findColor(tokens, "popover", "color.popover") ?: lerp(card, background, 0.1f)
        val primary = findColor(tokens, "primary", "color.primary") ?: fallback.primary
        val onPrimary = findColor(tokens, "primary-foreground", "on-primary", "color.primary-foreground")
            ?: if (primary.luminance() > 0.55f) Color(0xFF0A141C) else Color.White
        val secondary = findColor(tokens, "secondary", "color.secondary") ?: fallback.secondary
        val onSecondary = findColor(tokens, "secondary-foreground", "on-secondary")
            ?: if (secondary.luminance() > 0.55f) Color(0xFF0A141C) else Color.White
        val accent = findColor(tokens, "tertiary", "accent", "color.accent") ?: lerp(primary, secondary, 0.5f)
        val onAccent = findColor(tokens, "accent-foreground", "on-accent", "on-tertiary")
            ?: if (accent.luminance() > 0.55f) Color(0xFF0A141C) else Color.White
        val muted = findColor(tokens, "muted", "surface-variant", "sunken", "color.muted") ?: lerp(card, onBackground, 0.08f)
        val mutedFg = findColor(tokens, "muted-foreground", "on-surface-variant", "color.muted-foreground") ?: fallback.onSurfaceVariant
        val border = findColor(tokens, "border", "input", "line", "outline", "color.border") ?: fallback.outline
        val destructive = findColor(tokens, "destructive", "danger", "error", "color.destructive") ?: fallback.error
        val onDestructive = findColor(tokens, "destructive-foreground", "on-error")
            ?: if (destructive.luminance() > 0.55f) Color(0xFF1A0808) else Color.White

        val primaryContainer = findColor(tokens, "primary-container")
            ?: LobbyColorTokens.deriveContainerPair(card, primary, isDark).first
        val onPrimaryContainer = LobbyColorTokens.deriveContainerPair(card, primary, isDark).second
        val secondaryContainer = findColor(tokens, "secondary-container") ?: muted
        val onSecondaryContainer = LobbyColorTokens.deriveContainerPair(card, secondary, isDark).second
        val tertiaryContainer = LobbyColorTokens.deriveContainerPair(card, accent, isDark).first
        val onTertiaryContainer = LobbyColorTokens.deriveContainerPair(card, accent, isDark).second

        return LobbyColorTokens(
            background = background,
            onBackground = onBackground,
            surface = lerp(background, card, 0.55f),
            onSurface = cardFg,
            surfaceVariant = muted,
            onSurfaceVariant = mutedFg,
            surfaceContainerLow = lerp(background, card, 0.65f),
            surfaceContainer = card,
            surfaceContainerHigh = popover,
            surfaceContainerHighest = lerp(popover, onBackground, 0.07f),
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = accent,
            onTertiary = onAccent,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            outline = border,
            error = destructive,
            onError = onDestructive
        )
    }

    private fun buildAccentAdaptedLight(darkTokens: Map<String, String>, base: LobbyColorTokens): LobbyColorTokens {
        val primary = findColor(darkTokens, "primary", "color.primary") ?: base.primary
        val secondary = findColor(darkTokens, "secondary", "accent", "color.accent") ?: base.tertiary
        return base.copy(
            primary = primary,
            onPrimary = if (primary.luminance() > 0.55f) Color(0xFF0A141C) else Color.White,
            primaryContainer = LobbyColorTokens.deriveContainerPair(base.surfaceContainer, primary, isDark = false).first,
            onPrimaryContainer = LobbyColorTokens.deriveContainerPair(base.surfaceContainer, primary, isDark = false).second,
            tertiary = secondary
        )
    }

    private fun buildAccentAdaptedDark(lightTokens: Map<String, String>, base: LobbyColorTokens): LobbyColorTokens {
        val primary = findColor(lightTokens, "primary", "color.primary") ?: base.primary
        val secondary = findColor(lightTokens, "secondary", "accent", "color.accent") ?: base.tertiary
        return base.copy(
            primary = primary,
            onPrimary = if (primary.luminance() > 0.55f) Color(0xFF0A141C) else Color.White,
            primaryContainer = LobbyColorTokens.deriveContainerPair(base.surfaceContainer, primary, isDark = true).first,
            onPrimaryContainer = LobbyColorTokens.deriveContainerPair(base.surfaceContainer, primary, isDark = true).second,
            tertiary = secondary
        )
    }

    private fun inferFamilyFromVars(tokens: Map<String, String>, fallback: LobbyDesignFamily): LobbyDesignFamily {
        val explicit = findValue(tokens, "designfamily", "design-family", "family")?.uppercase()
        LobbyDesignFamily.values().firstOrNull { it.name == explicit || it.title.equals(explicit, ignoreCase = true) }?.let {
            return if (it == LobbyDesignFamily.CUSTOM) fallback else it
        }
        val radiusDp = findValue(tokens, "radius.base", "radius", "radius-base")?.let { ColorTokenParser.parseDimensionDpOrNull(it) }
        val translucent = findValue(tokens, "surface.translucent", "translucent")?.toBooleanStrictOrNull()
        return when {
            translucent == true -> LobbyDesignFamily.APPLE_GLASS
            radiusDp != null && radiusDp <= 8f -> LobbyDesignFamily.FLUENT_UI
            else -> fallback
        }
    }

    private fun applyStructuralShapeTokens(tokens: Map<String, String>, base: LobbyShapeTokens): LobbyShapeTokens {
        val baseRadius = findValue(tokens, "radius", "radius.base", "border-radius")?.let(ColorTokenParser::parseDimensionDpOrNull)
        val scaled = if (baseRadius != null) base.scaledFromBase(baseRadius) else base
        return scaled.copy(
            buttonRadiusDp = findValue(tokens, "radius.button", "radius-button")?.let(ColorTokenParser::parseDimensionDpOrNull) ?: scaled.buttonRadiusDp,
            cardRadiusDp = findValue(tokens, "radius.card", "radius-card")?.let(ColorTokenParser::parseDimensionDpOrNull) ?: scaled.cardRadiusDp,
            inputRadiusDp = findValue(tokens, "radius.input", "radius-input")?.let(ColorTokenParser::parseDimensionDpOrNull) ?: scaled.inputRadiusDp,
            dialogRadiusDp = findValue(tokens, "radius.dialog", "radius-dialog")?.let(ColorTokenParser::parseDimensionDpOrNull) ?: scaled.dialogRadiusDp,
            sheetTopRadiusDp = findValue(tokens, "radius.sheet", "radius-sheet")?.let(ColorTokenParser::parseDimensionDpOrNull) ?: scaled.sheetTopRadiusDp,
            dockRadiusDp = findValue(tokens, "radius.dock", "radius-dock")?.let(ColorTokenParser::parseDimensionDpOrNull) ?: scaled.dockRadiusDp
        )
    }

    private fun applyBorderTokens(tokens: Map<String, String>, base: LobbyBorderTokens): LobbyBorderTokens = base.copy(
        cardStrokeDp = findValue(tokens, "border.cardwidth", "border-card-width")?.let(ColorTokenParser::parseDimensionDpOrNull) ?: base.cardStrokeDp,
        inputStrokeDp = findValue(tokens, "border.inputwidth", "border-input-width")?.let(ColorTokenParser::parseDimensionDpOrNull) ?: base.inputStrokeDp,
        specularTopAlpha = findValue(tokens, "border.speculartopalpha", "specular-top-alpha")?.toFloatOrNull() ?: base.specularTopAlpha
    )

    private fun applySurfaceTokens(tokens: Map<String, String>, base: LobbySurfaceTokens): LobbySurfaceTokens = base.copy(
        translucentSurfaces = findValue(tokens, "surface.translucent", "translucent")?.toBooleanStrictOrNull() ?: base.translucentSurfaces,
        cardFillAlpha = findValue(tokens, "surface.cardalpha", "card-alpha")?.toFloatOrNull()?.coerceIn(0.25f, 1f) ?: base.cardFillAlpha,
        dockFillAlpha = findValue(tokens, "surface.dockalpha", "dock-alpha")?.toFloatOrNull()?.coerceIn(0.35f, 1f) ?: base.dockFillAlpha,
        ambientBackdropGlow = findValue(tokens, "surface.ambientglow", "ambient-glow")?.toBooleanStrictOrNull() ?: base.ambientBackdropGlow
    )

    private fun applyShadowTokens(tokens: Map<String, String>, base: LobbyShadowTokens): LobbyShadowTokens = base.copy(
        cardElevationDp = findValue(tokens, "shadow.cardelevation", "shadow-card")?.let(ColorTokenParser::parseDimensionDpOrNull) ?: base.cardElevationDp,
        dockElevationDp = findValue(tokens, "shadow.dockelevation", "shadow-dock")?.let(ColorTokenParser::parseDimensionDpOrNull) ?: base.dockElevationDp,
        dialogElevationDp = findValue(tokens, "shadow.dialogelevation", "shadow-dialog")?.let(ColorTokenParser::parseDimensionDpOrNull) ?: base.dialogElevationDp
    )

    private fun applyDimensionTokens(tokens: Map<String, String>, base: LobbyDimensionTokens): LobbyDimensionTokens = base.copy(
        primaryButtonHeightDp = findValue(tokens, "dimension.buttonheight", "button-height")?.let(ColorTokenParser::parseDimensionDpOrNull)?.coerceIn(36f, 68f) ?: base.primaryButtonHeightDp,
        inputMinHeightDp = findValue(tokens, "dimension.inputheight", "input-height")?.let(ColorTokenParser::parseDimensionDpOrNull)?.coerceIn(36f, 64f) ?: base.inputMinHeightDp,
        progressHeightDp = findValue(tokens, "dimension.progressheight", "progress-height")?.let(ColorTokenParser::parseDimensionDpOrNull)?.coerceIn(3f, 18f) ?: base.progressHeightDp,
        dockCenterLiftDp = findValue(tokens, "dimension.dockcenterlift")?.let(ColorTokenParser::parseDimensionDpOrNull)?.coerceIn(0f, 12f) ?: base.dockCenterLiftDp
    )

    private fun applyTypographyTokens(tokens: Map<String, String>, base: LobbyTypographyTokens): LobbyTypographyTokens {
        val fontRaw = findValue(tokens, "typography.fontchoice", "font-sans", "font.sans")?.lowercase()
        val fontChoice = when {
            fontRaw == null -> base.fontChoice
            fontRaw.contains("mono") -> LobbyFontChoice.MONO
            fontRaw.contains("rounded") || fontRaw.contains("sf pro") -> LobbyFontChoice.ROUNDED
            fontRaw.contains("segoe") || fontRaw.contains("system") -> LobbyFontChoice.SYSTEM_SANS
            fontRaw.contains("manrope") -> LobbyFontChoice.MANROPE
            else -> LobbyFontChoice.values().firstOrNull { it.name.equals(fontRaw, ignoreCase = true) } ?: base.fontChoice
        }
        val scale = findValue(tokens, "typography.scale", "font-scale")?.toFloatOrNull()?.coerceIn(0.85f, 1.2f) ?: base.scaleFactor
        val weight = findValue(tokens, "typography.headingweight", "heading-weight")?.let(ColorTokenParser::parseFontWeightOrNull) ?: base.headingBoldness
        return base.copy(fontChoice = fontChoice, scaleFactor = scale, headingBoldness = weight)
    }

    private fun applyMotionTokens(tokens: Map<String, String>, base: LobbyMotionTokens): LobbyMotionTokens = base.copy(
        spatialDamping = findValue(tokens, "motion.spatialdamping")?.toFloatOrNull()?.coerceIn(0.4f, 1.2f) ?: base.spatialDamping,
        spatialStiffness = findValue(tokens, "motion.spatialstiffness")?.toFloatOrNull()?.coerceIn(150f, 1200f) ?: base.spatialStiffness,
        effectDurationMs = findValue(tokens, "motion.effectdurationms", "duration-fast")?.let(ColorTokenParser::parseDurationMsOrNull)?.coerceIn(60, 600) ?: base.effectDurationMs,
        pressScale = findValue(tokens, "motion.pressscale")?.toFloatOrNull()?.coerceIn(0.90f, 1f) ?: base.pressScale
    )

    private fun applyComponentTokens(tokens: Map<String, String>, base: LobbyComponentTokens): LobbyComponentTokens {
        fun <T : Enum<T>> pick(vals: Array<T>, key: String, def: T): T =
            findValue(tokens, key)?.let { raw -> vals.firstOrNull { it.name.equals(raw, ignoreCase = true) } } ?: def
        return base.copy(
            switchStyle = pick(LobbySwitchStyle.values(), "component.switchstyle", base.switchStyle),
            progressStyle = pick(LobbyProgressStyle.values(), "component.progressstyle", base.progressStyle),
            spinnerStyle = pick(LobbySpinnerStyle.values(), "component.spinnerstyle", base.spinnerStyle),
            dockStyle = pick(LobbyDockStyle.values(), "component.dockstyle", base.dockStyle),
            inputStyle = pick(LobbyInputStyle.values(), "component.inputstyle", base.inputStyle),
            sliderStyle = pick(LobbySliderStyle.values(), "component.sliderstyle", base.sliderStyle),
            chipStyle = pick(LobbyChipStyle.values(), "component.chipstyle", base.chipStyle)
        )
    }

    private fun slugId(name: String): String {
        val clean = name.lowercase().replace(Regex("""[^a-z0-9]+"""), "_").trim('_')
        return "custom_${clean.ifEmpty { "theme" }.take(32)}"
    }
}
