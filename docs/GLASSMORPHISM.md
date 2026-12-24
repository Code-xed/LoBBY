# iOS-style glassmorphism guidance & LoBBY preset

Research notes behind the built-in **iOS Glassmorphism** theme
(`LobbyBuiltInThemes.IosGlassmorphism`, id `ios_glassmorphism`). The preset is
implemented with the shared design-token engine so it works on Android, iOS,
and the Compose Desktop client without platform-specific blur code.

## Guidance synthesis

### Apple Human Interface Guidelines / Liquid Glass

- **Use materials for hierarchy and legibility.** Apple's Materials guidance
  describes a translucent layer that lets background content show through while
  keeping foreground text and controls readable. The *regular* variant blurs and
  adjusts background luminosity to protect legibility; the *clear* variant is
  permanently transparent and needs a dimming layer behind it.
- **Respect accessibility settings.** Materials adapt when people enable
  Reduce Transparency, Increase Contrast, or Reduce Motion. Text contrast must
  not depend on the underlying wallpaper or content.
- **Keep glass to the floating control layer.** Apple recommends reducing
  custom backgrounds on controls/navigation so Liquid Glass can work, avoiding
  glass-on-glass layering, and using tint sparingly (primarily for key actions).
- **Optical cues are part of the material.** Specular highlights along top edges,
  soft edge falloff, and subtle depth separate glass from the content beneath.

### Production constraints (Compose Multiplatform & WCAG)

- **No GPU blur dependency.** True backdrop blur requires expensive render
  readback and has inconsistent support across Compose targets. A production
  cross-platform approximation uses a dense tinted fill, a soft vertical sheen,
  a top-lit hairline rim, and an ambient backdrop glow. Compose gradient and
  border drawing stays cheap and predictable.
- **Legibility floor.** Glass fills are kept at 82–94% opacity for cards,
  elevated surfaces, docks, sheets, and dialogs (the shared renderer also clamps
  fills to 76–96%). The shared glass tint token is capped at 25%; the preset uses
  6% so surfaces carry a hint of brand color without washing out text.
- **WCAG 2.2 AA contrast.** Normal text pairs target at least 4.5:1 and
  primary outline tokens target at least 3:1 against surfaces/backgrounds in
  both light and dark palettes; subtle dividers and decorative borders stay
  intentionally lower contrast. Tests assert the text, muted text, action,
  status, link/focus, and primary outline pairs in both palettes.
- **Touch targets & motion.** Primary/compact buttons and inputs are at least
  44 dp high. Motion uses high-damping springs with tweens for effects and turns
  off corner morphing; the app-wide Reduced/Off animation modes continue to
  apply.
- **Graceful fallback without system hooks.** This token-based preset does not
  read a platform Reduce Transparency flag directly; its 82–94% fills remain
  legible even if backdrop effects are disabled, and opaque surface tokens are
  available as a fallback.

## What the new preset changes

| Token group | Choice |
|---|---|
| Palette | iOS indigo/cyan/mint accents on mist light (`#EEF3FB`) and midnight dark (`#0A0E1A`) surfaces; contrast-checked foregrounds and outlines |
| Geometry | 26 dp cards, 30–32 dp dialogs/sheets, 36 dp dock, 999 dp pill buttons/chips, concentric dock item radii |
| Glass rendering | 82% card / 90% elevated / 86% dock / 94% sheet & dialog fills, 6% primary tint, vertical wash, 0.9 dp specular gradient border (`0.40` top, `0.09` bottom alpha) |
| Backdrop | Ambient radial indigo/cyan/mint glows from the palette; no flat background void |
| Controls | Cupertino-style switch/spinner/progress/slider, iOS frosted dock bar, filled pill fields, frosted glass chips |
| Motion | Damped springs (`0.88` damping, `440` stiffness), 200 ms effect tweens, `0.97` press scale, no corner morph on select |

The existing **Apple Liquid Glass** preset remains available as its own
family/preset (with its previous 3% grouped-row tint carried in the shared
token). The new theme uses the `IOS_GLASSMORPHISM` design family so custom
theme imports can use it as a base component family. The legacy `IOS_GLASS`
theme-pack value still migrates to `apple_glass` for compatibility.

## Implementation map

- `shared/src/commonMain/kotlin/app/localbridge/shared/design/presets/LobbyBuiltInThemes.kt`
  — preset definition, family mapping, and legacy-ID migration.
- `shared/src/commonMain/kotlin/app/localbridge/shared/design/LobbyThemeTokens.kt`
  — design families and `LobbySurfaceTokens.glassTintStrength`.
- `shared/src/commonMain/kotlin/app/localbridge/shared/design/LobbyThemeRegistry.kt`
  and `.../components/LobbyGroups.kt` — token-driven glass tinting.
- `shared/src/commonMain/kotlin/app/localbridge/shared/design/tokens/ThemeTokenImporter.kt`
  — W3C token export/import for the glass tint token and family inference.
- Android appearance picker and desktop settings both list all built-in themes;
  desktop saves `themeId` while migrating older `themePack` settings. Any preset
  can also be recolored with the adaptive palette collections in `LobbyPalettes.kt`
  while keeping its glass surfaces, shapes, and motion.
- `shared/src/commonTest/kotlin/app/localbridge/shared/ThemeTokenEngineTest.kt`
  — preset resolution, palette contrast floors, touch-target floors, and token round-trip.

## Sources

- [Apple Human Interface Guidelines — Materials](https://developer.apple.com/design/human-interface-guidelines/materials)
- [Apple Developer — Adopting Liquid Glass](https://developer.apple.com/documentation/technologyoverviews/adopting-liquid-glass)
- [WWDC25 — Meet Liquid Glass](https://developer.apple.com/videos/play/wwdc2025/219)
- [WCAG 2.2 — Contrast (Minimum)](https://www.w3.org/WAI/WCAG22/Understanding/contrast-minimum.html)
- [WCAG 2.2 — Non-text Contrast](https://www.w3.org/WAI/WCAG22/Understanding/non-text-contrast.html)
