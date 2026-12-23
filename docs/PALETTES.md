# Adaptive color palette collections

LoBBY ships eight original four-seed color collections that recolor any built-in
or custom theme while preserving that theme's design family, shapes, glass
surfaces, motion, and component styles. The default **Theme default** option
leaves the selected theme's own colors untouched.

## Collections

Each collection provides `(light, dark, jewel, base)` seeds. Complete light and
dark token sets are derived deterministically in sRGB (`LobbyPalettes.kt`):

| Palette | Light seed | Dark seed | Jewel seed | Base seed |
|---|---|---|---|---|
| Lobby Signal | `#006B5B` | `#55F2D0` | `#12B5A0` | `#07332D` |
| Cobalt | `#1E4FD7` | `#8FB7FF` | `#3F7BF2` | `#0D1F4D` |
| Orchid | `#7326C9` | `#DFA9FF` | `#A855F7` | `#2E1152` |
| Crimson | `#A51D48` | `#FF93AF` | `#E24B73` | `#4A1024` |
| Amber | `#995000` | `#FFC57D` | `#F28B2D` | `#3C1F08` |
| Evergreen | `#2E6E1E` | `#A6E073` | `#5FAF3D` | `#17310F` |
| Lagoon | `#006A80` | `#52E1F2` | `#0DBCD5` | `#05333F` |
| Terracotta | `#A13D20` | `#FFAC90` | `#EF6F4F` | `#421A0F` |

Derivation rules:

- **Light mode** uses the light seed as `primary`, the jewel seed as `secondary`,
  a 50/50 jewel/base tertiary blend, white-tinted surfaces from the jewel seed,
  dark text derived from the base seed, and light error/success/warning tokens.
- **Dark mode** uses the dark seed as `primary`, the jewel seed as `secondary`, a
  65/35 jewel/dark tertiary blend, black-tinted surfaces from the base seed,
  near-white text derived from the base seed, and dark error/success/warning
  tokens.
- Container tokens mix the surface and accent colors (16% light, 24% dark).
  Foregrounds are picked by whichever of `#081216` or white has the higher
  contrast against the resolved fill.

## Contrast and accessibility

`shared/src/commonTest/kotlin/app/localbridge/shared/ThemeTokenEngineTest.kt`
checks every collection in both light and dark modes:

- Text pairs (`onBackground`, `onSurface`, `onSurfaceVariant`, `onPrimary`,
  `onSecondary`, `onTertiary`, their containers, status/error text, links, focus,
  and inverse surface) meet at least 4.5:1.
- Non-text UI pairs (outline tokens and primary/tertiary accents against
  backgrounds and surfaces) meet at least 3:1.

The same derived values are used on Android, desktop, and the iOS `commonMain`
target without JCA, `java.*`, or `org.json` dependencies.

## Persistence and wiring

- **Shared design layer:** `LobbyPaletteCollections` and
  `LobbyThemeDefinition.withPalette(paletteId)` in
  `shared/src/commonMain/kotlin/app/localbridge/shared/design/LobbyPalettes.kt`.
  `LobbyExpressiveTheme` accepts `paletteId` and resolves the active theme with
  the selected collection before deriving the Material color scheme.
- **Android:** `LobbyAppearanceController` stores the selection in
  `SharedPreferences` under `color_palette`, normalizes unknown IDs to
  `theme_default`, includes it in config backups, and clears it when appearance
  is reset. The Appearance page in Settings shows palette chips with a seed-color
  preview; unknown persisted IDs fall back to theme default.
- **Desktop:** `DesktopSettings.paletteId` persists to `settings.json` in
  `SettingsStore` and is normalized on both load and save. The desktop Settings
  screen offers the same palette chips and applies the selection with the theme.
- **Landing page:** `docs/index.html` exposes the same eight collections plus
  System / Light / Dark appearance modes in a keyboard-accessible **Look**
  popover. Selections are stored locally (`lobby.palette`, `lobby.mode`), update
  CSS custom properties, follow system scheme changes while set to System, and
  respect `prefers-reduced-motion`.

## Design notes

This feature follows the four-seed adaptive palette direction explored in the
MIT-licensed Bytween app, but all LoBBY palette values, naming, landing-page UI,
and implementation were written fresh for LoBBY; no Bytween assets, branding,
screenshots, or code were copied.
