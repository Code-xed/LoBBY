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
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Imports and exports universal design token payloads compatible with:
 * 1. **TailwindThemeMaker** CSS (`:root { ... } .dark { ... }` / `@theme`), single preset JSON
 *    (`{ name, spec, harmonyType, tokens, darkTokens }`), and bundle JSON (`{ themes: [...] }`)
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

    sealed class BundleImportResult {
        data class Success(val themes: List<LobbyThemeDefinition>) : BundleImportResult()
        data class Failure(val reason: String) : BundleImportResult()
    }

    /**
     * Auto-detects TailwindThemeMaker CSS, TailwindThemeMaker preset/bundle JSON,
     * or W3C Design Tokens JSON and converts the payload into a [LobbyThemeDefinition].
     */
    fun importTheme(
        rawInput: String,
        preferredName: String? = null,
        baseFamily: LobbyDesignFamily = LobbyDesignFamily.MATERIAL_3
    ): ImportResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ImportResult.Failure("Paste W3C JSON or TailwindThemeMaker CSS/JSON first.")

        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            val parsed = KmpJsonParser.parseOrNull(trimmed)
                ?: return ImportResult.Failure("Invalid JSON syntax.")
            return when (parsed) {
                is KmpJsonElement.JsonArray -> pickThemeFromBundle(parsed.items, preferredName, baseFamily)
                is KmpJsonElement.JsonObject -> {
                    val bundleArray = parsed.asArray("themes")
                    if (bundleArray != null) {
                        pickThemeFromBundle(bundleArray.items, preferredName, baseFamily)
                    } else {
                        importFromJsonObject(parsed, preferredName, baseFamily)
                    }
                }
                else -> ImportResult.Failure("JSON root must be a theme object, a bundle with 'themes', or an array.")
            }
        }
        return importFromCss(trimmed, preferredName, baseFamily)
    }

    /**
     * Imports either a single theme OR a full TailwindThemeMaker `themes.json` bundle / JSON array.
     */
    fun importThemeBundle(
        rawInput: String,
        preferredName: String? = null,
        baseFamily: LobbyDesignFamily = LobbyDesignFamily.MATERIAL_3
    ): BundleImportResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return BundleImportResult.Failure("Paste W3C JSON or TailwindThemeMaker CSS/JSON first.")

        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            val parsed = KmpJsonParser.parseOrNull(trimmed)
                ?: return BundleImportResult.Failure("Invalid JSON syntax.")
            val items = when (parsed) {
                is KmpJsonElement.JsonArray -> parsed.items
                is KmpJsonElement.JsonObject -> parsed.asArray("themes")?.items
                else -> null
            }
            if (items != null) {
                val imported = items.mapNotNull { el ->
                    val obj = el as? KmpJsonElement.JsonObject ?: return@mapNotNull null
                    (importFromJsonObject(obj, null, baseFamily) as? ImportResult.Success)?.theme
                }
                if (imported.isEmpty()) {
                    return BundleImportResult.Failure("Bundle contained no valid themes.")
                }
                if (!preferredName.isNullOrBlank()) {
                    val needle = preferredName.trim()
                    val matched = imported.firstOrNull {
                        it.name.equals(needle, ignoreCase = true) || it.id.contains(slugId(needle))
                    }
                    if (matched != null) return BundleImportResult.Success(listOf(matched))
                }
                return BundleImportResult.Success(imported)
            }
        }

        return when (val single = importTheme(trimmed, preferredName, baseFamily)) {
            is ImportResult.Success -> BundleImportResult.Success(listOf(single.theme))
            is ImportResult.Failure -> BundleImportResult.Failure(single.reason)
        }
    }

    private fun pickThemeFromBundle(
        items: List<KmpJsonElement>,
        preferredName: String?,
        baseFamily: LobbyDesignFamily
    ): ImportResult {
        val objects = items.mapNotNull { it as? KmpJsonElement.JsonObject }
        if (objects.isEmpty()) return ImportResult.Failure("Bundle 'themes' array is empty.")

        val needle = preferredName?.trim()?.takeIf { it.isNotEmpty() }
        val target = if (needle != null) {
            objects.firstOrNull { obj ->
                val objName = obj.asString("name") ?: obj.asObject("spec")?.asString("name")
                objName?.equals(needle, ignoreCase = true) == true
            } ?: objects.first()
        } else {
            objects.first()
        }
        return importFromJsonObject(target, preferredName, baseFamily)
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
            parseCssDeclarations(css, darkVars)
        }

        if (lightVars.isEmpty() && darkVars.isEmpty()) {
            return ImportResult.Failure("No CSS variables (e.g. --background, --primary, --radius) found.")
        }

        val resolvedLightRaw = if (lightVars.isNotEmpty()) lightVars else darkVars
        val resolvedDarkRaw = if (darkVars.isNotEmpty()) darkVars else lightVars

        val mergedMeta = resolvedLightRaw + resolvedDarkRaw
        val inferredFamily = inferFamilyFromVars(mergedMeta, baseFamily)
        val template = applyVibeOverrides(mergedMeta, LobbyBuiltInThemes.byFamily(inferredFamily))

        val lightColors = buildColorTokens(resolvedLightRaw, template.lightColors, isDark = false)
        val darkColors = buildColorTokens(resolvedDarkRaw, template.darkColors, isDark = true)
        val title = preferredName?.trim()?.takeIf { it.isNotEmpty() }
            ?: mergedMeta["theme-name"]?.takeIf { it.isNotBlank() }
            ?: "Imported ${template.name}"

        return ImportResult.Success(
            assembleThemeDefinition(
                title = title,
                subtitle = "TailwindThemeMaker CSS · ${inferredFamily.title}",
                family = inferredFamily,
                template = template,
                lightColors = lightColors,
                darkColors = darkColors,
                meta = mergedMeta,
                sourceFormat = "tailwind-theme-maker-css"
            )
        )
    }

    private fun importFromJsonObject(
        root: KmpJsonElement.JsonObject,
        preferredName: String?,
        baseFamily: LobbyDesignFamily
    ): ImportResult {
        val specNode = root.asObject("spec")
        val rawName = preferredName?.trim()?.takeIf { it.isNotEmpty() }
            ?: root.asString("name")
            ?: specNode?.asString("name")
            ?: root.asString("title")
            ?: root.asString("\$name")

        // Support nested modes:
        // 1. TailwindThemeMaker preset: { spec, tokens, darkTokens }
        // 2. TailwindThemeMaker CSS-vars JSON: { cssVars: { light, dark } }
        // 3. W3C DTCG JSON / LoBBY round-trip: { light, dark } or { lightColors, darkColors } or single-mode
        val cssVarsObj = root.asObject("cssVars") ?: root
        val lightNode = cssVarsObj.asObject("light")
            ?: root.asObject("lightColors")
            ?: root.asObject("tokens")
        val darkNode = cssVarsObj.asObject("dark")
            ?: root.asObject("darkColors")
            ?: root.asObject("darkTokens")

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

        // Exclude mode-specific prefixes from shared metadata so light tokens never leak dark values or vice versa.
        val modePrefixes = listOf(
            "light.", "dark.",
            "cssvars.light.", "cssvars.dark.",
            "lightcolors.", "darkcolors.",
            "tokens.", "darktokens."
        )
        val sharedWithoutModes = flatAll.filterKeys { key ->
            modePrefixes.none { prefix -> key.startsWith(prefix) }
        }

        if (lightFlat.isEmpty() && darkFlat.isEmpty() && sharedWithoutModes.isEmpty()) {
            return ImportResult.Failure("No recognizable design tokens found in JSON.")
        }

        val effectiveLight = (sharedWithoutModes + lightFlat).toMutableMap()
        val effectiveDark = (sharedWithoutModes + darkFlat).toMutableMap()
        val mergedAll = sharedWithoutModes + lightFlat + darkFlat

        val inferredFamily = inferFamilyFromVars(mergedAll, baseFamily)
        val template = applyVibeOverrides(mergedAll, LobbyBuiltInThemes.byFamily(inferredFamily))

        // Detect single-mode W3C / CSS-vars export without separate light & dark objects
        val lightBgSample = findColor(
            effectiveLight,
            "background", "bg-page", "color.background", "canvas"
        )
        val hasExplicitModes = lightNode != null || darkNode != null
        val isSingleLightExport = !hasExplicitModes && (lightBgSample?.luminance() ?: 0f) > 0.5f
        val isSingleDarkExport = !hasExplicitModes && lightBgSample != null && lightBgSample.luminance() <= 0.5f

        val lightColors = if (isSingleDarkExport) {
            buildAccentAdapted(effectiveDark, template.lightColors, isDark = false)
        } else {
            buildColorTokens(effectiveLight, template.lightColors, isDark = false)
        }

        val darkColors = if (isSingleLightExport) {
            buildAccentAdapted(effectiveLight, template.darkColors, isDark = true)
        } else {
            buildColorTokens(effectiveDark, template.darkColors, isDark = true)
        }

        val hasDtcgMarkers = containsW3cMarker(root)
        val isTtmPreset = root.asObject("tokens") != null || root.asObject("darkTokens") != null
        val sourceFormat = when {
            hasDtcgMarkers -> "w3c-dtcg-json"
            isTtmPreset -> "tailwind-theme-maker-preset"
            else -> "tailwind-theme-maker-json"
        }
        val title = rawName ?: when (sourceFormat) {
            "w3c-dtcg-json" -> "W3C Token Theme"
            else -> "TailwindThemeMaker Theme"
        }
        val vibeLabel = findValue(mergedAll, "vibe", "spec.vibe")?.lowercase()
        val subtitle = when {
            hasDtcgMarkers -> "W3C Design Tokens · ${inferredFamily.title}"
            vibeLabel != null -> "TailwindThemeMaker ($vibeLabel) · ${inferredFamily.title}"
            else -> "TailwindThemeMaker · ${inferredFamily.title}"
        }

        return ImportResult.Success(
            assembleThemeDefinition(
                title = title,
                subtitle = subtitle,
                family = inferredFamily,
                template = template,
                lightColors = lightColors,
                darkColors = darkColors,
                meta = mergedAll,
                sourceFormat = sourceFormat
            )
        )
    }

    private fun assembleThemeDefinition(
        title: String,
        subtitle: String,
        family: LobbyDesignFamily,
        template: LobbyThemeDefinition,
        lightColors: LobbyColorTokens,
        darkColors: LobbyColorTokens,
        meta: Map<String, String>,
        sourceFormat: String
    ): LobbyThemeDefinition = LobbyThemeDefinition(
        id = slugId(title),
        name = title,
        subtitle = subtitle,
        family = family,
        lightColors = lightColors,
        darkColors = darkColors,
        shapes = applyStructuralShapeTokens(meta, template.shapes),
        borders = applyBorderTokens(meta, template.borders),
        surfaces = applySurfaceTokens(meta, template.surfaces),
        shadows = applyShadowTokens(meta, template.shadows),
        dimensions = applyDimensionTokens(meta, template.dimensions),
        typography = applyTypographyTokens(meta, template.typography),
        motion = applyMotionTokens(meta, template.motion),
        components = applyComponentTokens(meta, template.components),
        sourceFormat = sourceFormat
    )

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
            append("\"surface\":${colorObj(c.surface)},")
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
            append("\"success\":${colorObj(c.success)},")
            append("\"warning\":${colorObj(c.warning)},")
            append("\"info\":${colorObj(c.info)},")
            append("\"border\":${colorObj(c.outline)},")
            append("\"border-subtle\":${colorObj(c.outlineVariant)},")
            append("\"ring\":${colorObj(c.focusRing)},")
            append("\"text-link\":${colorObj(c.link)},")
            append("\"skeleton\":${colorObj(c.skeleton)},")
            append("\"input\":${colorObj(c.outline)}")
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
            append("    \"glassTint\": ${numObj(sf.glassTintStrength)},\n")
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
        for (k in keys) {
            val match = tokens.entries.firstOrNull { (ek, _) -> ek.endsWith(".$k") || ek == k }
            if (match != null) return match.value
        }
        return null
    }

    private fun findColor(tokens: Map<String, String>, vararg keys: String): Color? =
        findValue(tokens, *keys)?.let { ColorTokenParser.parseColorOrNull(it) }

    /** Alpha-composites a potentially translucent foreground token onto an opaque surface. */
    private fun compositeOver(fg: Color, bg: Color): Color {
        if (fg.alpha >= 0.99f) return fg
        val a = fg.alpha.coerceIn(0f, 1f)
        return Color(
            red = fg.red * a + bg.red * (1f - a),
            green = fg.green * a + bg.green * (1f - a),
            blue = fg.blue * a + bg.blue * (1f - a),
            alpha = 1f
        )
    }

    private fun contrastingForeground(surface: Color): Color =
        if (surface.luminance() > 0.45f) Color(0xFF0A141C) else Color.White

    private fun isAchromaticNeutral(color: Color): Boolean {
        val chroma = max(color.red, max(color.green, color.blue)) - min(color.red, min(color.green, color.blue))
        return chroma < 0.06f && (color.luminance() > 0.88f || color.luminance() < 0.06f)
    }

    private fun extractGradientColors(raw: String?): List<Color> {
        if (raw.isNullOrBlank()) return emptyList()
        val tokenRegex = Regex("""(#[0-9a-fA-F]{3,8}|(?:rgba?|hsla?|oklch)\([^)]*\))""")
        return tokenRegex.findAll(raw).mapNotNull { ColorTokenParser.parseColorOrNull(it.value) }.toList()
    }

    private fun buildColorTokens(
        tokens: Map<String, String>,
        fallback: LobbyColorTokens,
        isDark: Boolean
    ): LobbyColorTokens {
        val background = findColor(tokens, "background", "bg-page", "color.background", "canvas")
            ?: fallback.background
        // Derive effective polarity from actual background luminance so dark-first presets
        // (Netflix, Spotify Music, JioCinema) render dark contrast even under `tokens`.
        val effectiveDark = isDark || background.luminance() < 0.42f

        val onBackground = findColor(tokens, "foreground", "on-background", "text-heading", "color.foreground", "ink")
            ?: contrastingForeground(background)

        val surfaceBaseRaw = findColor(tokens, "surface", "bg-surface")
        val elevatedRaw = findColor(tokens, "card", "bg-elevated", "color.card", "panel")
        val card = elevatedRaw ?: surfaceBaseRaw ?: fallback.surfaceContainer
        val surfaceBase = surfaceBaseRaw ?: lerp(background, card, 0.55f)
        val surfaceLow = if (surfaceBaseRaw != null && elevatedRaw != null) {
            surfaceBaseRaw
        } else {
            lerp(background, card, 0.65f)
        }

        val cardFg = findColor(tokens, "card-foreground", "on-surface", "text-body", "color.card-foreground")
            ?: onBackground
        val popover = findColor(tokens, "popover", "color.popover")
            ?: lerp(card, onBackground, if (effectiveDark) 0.06f else 0.03f)
        val muted = findColor(tokens, "muted", "surface-variant", "bg-sunken", "sunken", "color.muted")
            ?: lerp(card, onBackground, 0.08f)
        val mutedFg = findColor(tokens, "muted-foreground", "on-surface-variant", "text-muted", "color.muted-foreground")
            ?: fallback.onSurfaceVariant

        // Primary: `brand-default` takes precedence over `spec.brand` (e.g. Apple Premium #000000/#ffffff override).
        val primary = findColor(tokens, "primary", "brand-default", "color.primary") ?: fallback.primary
        val brandLight = findColor(tokens, "brand-light")
        val brandDark = findColor(tokens, "brand-dark")
        val brandSubtle = findColor(tokens, "brand-subtle")
        val onPrimaryRaw = findColor(tokens, "primary-foreground", "on-primary", "brand-foreground", "color.primary-foreground")
        val onPrimary = if (onPrimaryRaw != null && contrastRatioDiff(onPrimaryRaw, primary) >= 0.25f) {
            onPrimaryRaw
        } else {
            contrastingForeground(primary)
        }

        // Accent / secondary / tertiary with monochrome guard (Netflix, Apple Premium have accent-default == #ffffff)
        val accentRaw = findColor(tokens, "accent-default", "accent", "color.accent")
        val accentLight = findColor(tokens, "accent-light")
        val explicitSecondary = findColor(tokens, "secondary", "color.secondary")
        val explicitTertiary = findColor(tokens, "tertiary")
        val accentIsMonochrome = accentRaw != null && isAchromaticNeutral(accentRaw)

        val secondary = explicitSecondary ?: when {
            accentRaw != null && !accentIsMonochrome -> accentRaw
            brandLight != null && colorDistance(brandLight, primary) > 0.08f -> brandLight
            brandDark != null && colorDistance(brandDark, primary) > 0.08f -> brandDark
            else -> lerp(primary, onBackground, 0.28f)
        }
        val onSecondary = findColor(tokens, "secondary-foreground", "on-secondary")
            ?: contrastingForeground(secondary)

        val tertiary = explicitTertiary ?: when {
            accentLight != null && !isAchromaticNeutral(accentLight) -> accentLight
            accentRaw != null && !accentIsMonochrome -> lerp(primary, accentRaw, 0.5f)
            brandLight != null && colorDistance(brandLight, secondary) > 0.06f -> brandLight
            else -> findColor(tokens, "info-default", "info") ?: fallback.tertiary
        }
        val onTertiary = findColor(tokens, "accent-foreground", "on-accent", "on-tertiary")
            ?.takeIf { !accentIsMonochrome && contrastRatioDiff(it, tertiary) >= 0.25f }
            ?: contrastingForeground(tertiary)

        val border = findColor(tokens, "border", "border-default", "input", "line", "outline", "color.border")
            ?.let { if (it.alpha < 0.99f) compositeOver(it, card) else it }
            ?: fallback.outline
        val borderSubtle = findColor(tokens, "border-subtle", "outline-variant")
            ?.let { if (it.alpha < 0.99f) compositeOver(it, surfaceBase) else it }
            ?: lerp(card, border, 0.55f)
        val focusRing = findColor(tokens, "ring", "border-focus")
            ?.let { if (it.alpha < 0.99f) compositeOver(it, card) else it }
            ?: primary

        val success = findColor(tokens, "success", "success-default") ?: tertiary
        val warning = findColor(tokens, "warning", "warning-default") ?: fallback.warning
        val info = findColor(tokens, "info", "info-default") ?: primary
        val destructive = findColor(tokens, "destructive", "danger", "error", "error-default", "color.destructive")
            ?: fallback.error
        val onDestructive = findColor(tokens, "destructive-foreground", "on-error")
            ?.takeIf { contrastRatioDiff(it, destructive) >= 0.25f }
            ?: contrastingForeground(destructive)

        val derivedPrimaryPair = LobbyColorTokens.deriveContainerPair(card, primary, effectiveDark)
        val primaryContainer = findColor(tokens, "primary-container")
            ?: brandSubtle?.let { compositeOver(it, card) }
            ?: derivedPrimaryPair.first
        val onPrimaryContainer = if (findColor(tokens, "primary-container") == null && brandSubtle != null) {
            contrastingForeground(primaryContainer)
        } else {
            derivedPrimaryPair.second
        }

        val accentSubtle = findColor(tokens, "accent-subtle")?.takeIf { !accentIsMonochrome }
        val secondaryPair = LobbyColorTokens.deriveContainerPair(card, secondary, effectiveDark)
        val secondaryContainer = findColor(tokens, "secondary-container")
            ?: accentSubtle?.let { compositeOver(it, card) }
            ?: secondaryPair.first
        val onSecondaryContainer = contrastingForeground(secondaryContainer)

        val tertiaryPair = LobbyColorTokens.deriveContainerPair(card, tertiary, effectiveDark)
        val linkColor = findColor(tokens, "text-link")
            ?.takeIf { contrastRatioDiff(it, surfaceBase) >= 0.14f }
            ?: primary

        val inverseOnSurface = findColor(tokens, "text-inverse")
            ?: if (effectiveDark) Color(0xFF0A141C) else Color.White
        val inverseSurface = onBackground

        val rawSkeleton = findColor(tokens, "skeleton")
        val skeleton = if (rawSkeleton != null && contrastRatioDiff(rawSkeleton, card) in 0.04f..0.42f) {
            rawSkeleton
        } else {
            lerp(card, onSurfaceFallback(cardFg, effectiveDark), 0.14f)
        }

        val gradientStops = extractGradientColors(findValue(tokens, "gradient-brand"))
        val gradStart = gradientStops.firstOrNull() ?: brandDark ?: primary
        val gradEnd = gradientStops.getOrNull(1)?.takeIf { !isAchromaticNeutral(it) } ?: tertiary

        val shadowBrandColor = extractGradientColors(findValue(tokens, "shadow-brand")).firstOrNull()
            ?: primary.copy(alpha = 0.22f)
        val overlayScrim = findColor(tokens, "overlay") ?: fallback.scrim

        return LobbyColorTokens(
            background = background,
            onBackground = onBackground,
            surface = surfaceBase,
            onSurface = cardFg,
            surfaceVariant = muted,
            onSurfaceVariant = mutedFg,
            surfaceContainerLow = surfaceLow,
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
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryPair.first,
            onTertiaryContainer = tertiaryPair.second,
            outline = border,
            error = destructive,
            onError = onDestructive,
            success = success,
            warning = warning,
            info = info,
            outlineVariant = borderSubtle,
            focusRing = focusRing,
            link = linkColor,
            inverseSurface = inverseSurface,
            inverseOnSurface = inverseOnSurface,
            skeleton = skeleton,
            successContainer = LobbyColorTokens.deriveContainerPair(card, success, effectiveDark).first,
            warningContainer = LobbyColorTokens.deriveContainerPair(card, warning, effectiveDark).first,
            errorContainer = LobbyColorTokens.deriveContainerPair(card, destructive, effectiveDark).first,
            infoContainer = LobbyColorTokens.deriveContainerPair(card, info, effectiveDark).first,
            brandGradientStart = gradStart,
            brandGradientEnd = gradEnd,
            brandGlow = shadowBrandColor,
            scrim = overlayScrim
        )
    }

    private fun onSurfaceFallback(fg: Color, effectiveDark: Boolean): Color =
        if ((effectiveDark && fg.luminance() > 0.3f) || (!effectiveDark && fg.luminance() < 0.7f)) fg
        else if (effectiveDark) Color.White else Color.Black

    private fun contrastRatioDiff(a: Color, b: Color): Float = abs(a.luminance() - b.luminance())

    private fun colorDistance(a: Color, b: Color): Float =
        abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue)

    private fun buildAccentAdapted(
        sourceTokens: Map<String, String>,
        base: LobbyColorTokens,
        isDark: Boolean
    ): LobbyColorTokens {
        val primary = findColor(sourceTokens, "primary", "brand-default", "color.primary") ?: base.primary
        val secondary = findColor(sourceTokens, "secondary", "accent", "accent-default", "color.accent")
            ?.takeIf { !isAchromaticNeutral(it) }
            ?: base.tertiary
        val primaryPair = LobbyColorTokens.deriveContainerPair(base.surfaceContainer, primary, isDark = isDark)
        return base.copy(
            primary = primary,
            onPrimary = contrastingForeground(primary),
            primaryContainer = primaryPair.first,
            onPrimaryContainer = primaryPair.second,
            tertiary = secondary,
            link = primary,
            focusRing = primary
        )
    }

    private fun inferFamilyFromVars(tokens: Map<String, String>, fallback: LobbyDesignFamily): LobbyDesignFamily {
        val explicit = findValue(tokens, "designfamily", "design-family", "family")?.uppercase()
        LobbyDesignFamily.values().firstOrNull { it.name == explicit || it.title.equals(explicit, ignoreCase = true) }?.let {
            return if (it == LobbyDesignFamily.CUSTOM) fallback else it
        }
        val vibe = findValue(tokens, "vibe", "spec.vibe")?.lowercase()
        when (vibe) {
            "glassmorphism", "ios glassmorphism" -> return LobbyDesignFamily.IOS_GLASSMORPHISM
            "glass" -> return LobbyDesignFamily.APPLE_GLASS
            "brutalist", "cyber" -> return LobbyDesignFamily.FLUENT_UI
        }
        val radiusDp = findValue(tokens, "radius.base", "radius", "radius-base", "radius-md", "radius-lg")
            ?.let { ColorTokenParser.parseDimensionDpOrNull(it) }
        val translucent = findValue(tokens, "surface.translucent", "translucent")?.toBooleanStrictOrNull()
        return when {
            translucent == true -> LobbyDesignFamily.APPLE_GLASS
            radiusDp != null && radiusDp <= 8f -> LobbyDesignFamily.FLUENT_UI
            else -> fallback
        }
    }

    private fun applyVibeOverrides(tokens: Map<String, String>, template: LobbyThemeDefinition): LobbyThemeDefinition {
        return when (findValue(tokens, "vibe", "spec.vibe")?.lowercase()) {
            "brutalist" -> template.copy(
                borders = template.borders.copy(cardStrokeDp = max(template.borders.cardStrokeDp, 2f)),
                typography = template.typography.copy(headingBoldness = 800),
                motion = template.motion.copy(cornerMorphOnSelect = false)
            )
            "cyber" -> template.copy(
                borders = template.borders.copy(cardStrokeDp = max(template.borders.cardStrokeDp, 1.5f)),
                surfaces = template.surfaces.copy(ambientBackdropGlow = true),
                motion = template.motion.copy(spatialStiffness = max(template.motion.spatialStiffness, 620f))
            )
            "bold" -> template.copy(
                typography = template.typography.copy(headingBoldness = max(template.typography.headingBoldness, 750))
            )
            "minimal" -> template.copy(
                borders = template.borders.copy(cardStrokeDp = max(template.borders.cardStrokeDp, 1f)),
                shadows = template.shadows.copy(cardElevationDp = 0f)
            )
            else -> template
        }
    }

    private fun applyStructuralShapeTokens(tokens: Map<String, String>, base: LobbyShapeTokens): LobbyShapeTokens {
        val rawBase = findValue(tokens, "radius", "radius.base", "border-radius", "radius-md", "radius-lg")
            ?.let(ColorTokenParser::parseDimensionDpOrNull)
            ?.takeIf { it < 900f }
        val scaled = if (rawBase != null) base.scaledFromBase(rawBase) else base
        val chipFull = findValue(tokens, "radius.chip", "radius-chip", "radius-full")
            ?.let(ColorTokenParser::parseDimensionDpOrNull)
            ?.let { if (it >= 900f) 999f else it.coerceIn(2f, 999f) }
        return scaled.copy(
            buttonRadiusDp = findValue(tokens, "radius.button", "radius-button", "radius-md")
                ?.let(ColorTokenParser::parseDimensionDpOrNull) ?: scaled.buttonRadiusDp,
            cardRadiusDp = findValue(tokens, "radius.card", "radius-card", "radius-xl", "radius-lg")
                ?.let(ColorTokenParser::parseDimensionDpOrNull)?.coerceAtMost(32f) ?: scaled.cardRadiusDp,
            inputRadiusDp = findValue(tokens, "radius.input", "radius-input", "radius-md", "radius-sm")
                ?.let(ColorTokenParser::parseDimensionDpOrNull)?.coerceAtMost(24f) ?: scaled.inputRadiusDp,
            chipRadiusDp = chipFull ?: scaled.chipRadiusDp,
            dialogRadiusDp = findValue(tokens, "radius.dialog", "radius-dialog", "radius-2xl")
                ?.let(ColorTokenParser::parseDimensionDpOrNull)?.coerceAtMost(36f) ?: scaled.dialogRadiusDp,
            sheetTopRadiusDp = findValue(tokens, "radius.sheet", "radius-sheet", "radius-2xl")
                ?.let(ColorTokenParser::parseDimensionDpOrNull)?.coerceAtMost(36f) ?: scaled.sheetTopRadiusDp,
            dockRadiusDp = findValue(tokens, "radius.dock", "radius-dock")
                ?.let(ColorTokenParser::parseDimensionDpOrNull) ?: scaled.dockRadiusDp
        )
    }

    private fun applyBorderTokens(tokens: Map<String, String>, base: LobbyBorderTokens): LobbyBorderTokens = base.copy(
        cardStrokeDp = findValue(tokens, "border.cardwidth", "border-card-width")?.let(ColorTokenParser::parseDimensionDpOrNull) ?: base.cardStrokeDp,
        inputStrokeDp = findValue(tokens, "border.inputwidth", "border-input-width")?.let(ColorTokenParser::parseDimensionDpOrNull) ?: base.inputStrokeDp,
        specularTopAlpha = findValue(tokens, "border.speculartopalpha", "specular-top-alpha")?.toFloatOrNull() ?: base.specularTopAlpha
    )

    private fun applySurfaceTokens(tokens: Map<String, String>, base: LobbySurfaceTokens): LobbySurfaceTokens {
        val overlayAlpha = findColor(tokens, "overlay")?.alpha?.takeIf { it in 0.1f..0.95f }
        return base.copy(
            translucentSurfaces = findValue(tokens, "surface.translucent", "translucent")?.toBooleanStrictOrNull() ?: base.translucentSurfaces,
            cardFillAlpha = findValue(tokens, "surface.cardalpha", "card-alpha")?.toFloatOrNull()?.coerceIn(0.25f, 1f) ?: base.cardFillAlpha,
            dockFillAlpha = findValue(tokens, "surface.dockalpha", "dock-alpha")?.toFloatOrNull()?.coerceIn(0.35f, 1f) ?: base.dockFillAlpha,
            glassTintStrength = findValue(tokens, "surface.glasstint", "glass-tint-strength")?.toFloatOrNull()?.coerceIn(0f, 0.25f) ?: base.glassTintStrength,
            scrimAlpha = overlayAlpha ?: base.scrimAlpha,
            ambientBackdropGlow = findValue(tokens, "surface.ambientglow", "ambient-glow")?.toBooleanStrictOrNull() ?: base.ambientBackdropGlow
        )
    }

    private fun applyShadowTokens(tokens: Map<String, String>, base: LobbyShadowTokens): LobbyShadowTokens = base.copy(
        cardElevationDp = findValue(tokens, "shadow.cardelevation")?.let(ColorTokenParser::parseDimensionDpOrNull) ?: base.cardElevationDp,
        dockElevationDp = findValue(tokens, "shadow.dockelevation")?.let(ColorTokenParser::parseDimensionDpOrNull) ?: base.dockElevationDp,
        dialogElevationDp = findValue(tokens, "shadow.dialogelevation")?.let(ColorTokenParser::parseDimensionDpOrNull) ?: base.dialogElevationDp
    )

    private fun applyDimensionTokens(tokens: Map<String, String>, base: LobbyDimensionTokens): LobbyDimensionTokens {
        // Infer comfortable vs compact vs spacious density from Tailwind `spacing-4` when explicit dims are absent.
        val densityBase = findValue(tokens, "spacing-4")?.let(ColorTokenParser::parseDimensionDpOrNull)
        val densityHPad = densityBase?.coerceIn(12f, 24f) ?: base.cardHorizontalPaddingDp
        val densityVPad = densityBase?.let { (it * 0.85f).coerceIn(10f, 20f) } ?: base.cardVerticalPaddingDp
        return base.copy(
            primaryButtonHeightDp = findValue(tokens, "dimension.buttonheight", "button-height")?.let(ColorTokenParser::parseDimensionDpOrNull)?.coerceIn(36f, 68f) ?: base.primaryButtonHeightDp,
            inputMinHeightDp = findValue(tokens, "dimension.inputheight", "input-height")?.let(ColorTokenParser::parseDimensionDpOrNull)?.coerceIn(36f, 64f) ?: base.inputMinHeightDp,
            progressHeightDp = findValue(tokens, "dimension.progressheight", "progress-height")?.let(ColorTokenParser::parseDimensionDpOrNull)?.coerceIn(3f, 18f) ?: base.progressHeightDp,
            dockCenterLiftDp = findValue(tokens, "dimension.dockcenterlift")?.let(ColorTokenParser::parseDimensionDpOrNull)?.coerceIn(0f, 12f) ?: base.dockCenterLiftDp,
            cardHorizontalPaddingDp = densityHPad,
            cardVerticalPaddingDp = densityVPad
        )
    }

    private fun applyTypographyTokens(tokens: Map<String, String>, base: LobbyTypographyTokens): LobbyTypographyTokens {
        val fontRaw = findValue(tokens, "typography.fontchoice", "font-sans", "font.sans", "font-family-sans")?.lowercase()
        val fontChoice = when {
            fontRaw == null -> base.fontChoice
            fontRaw.contains("manrope") -> LobbyFontChoice.MANROPE
            fontRaw.contains("rounded") || fontRaw.contains("sf pro") -> LobbyFontChoice.ROUNDED
            fontRaw.contains("jetbrains") || fontRaw.contains("fira code") -> LobbyFontChoice.MONO
            fontRaw.contains("segoe") -> LobbyFontChoice.SYSTEM_SANS
            else -> LobbyFontChoice.values().firstOrNull { it.name.equals(fontRaw, ignoreCase = true) } ?: base.fontChoice
        }
        val scale = findValue(tokens, "typography.scale", "font-scale")?.toFloatOrNull()?.coerceIn(0.85f, 1.2f) ?: base.scaleFactor
        val weight = findValue(tokens, "typography.headingweight", "heading-weight", "font-weight-bold")?.let(ColorTokenParser::parseFontWeightOrNull) ?: base.headingBoldness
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
