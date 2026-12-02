# LoBBY 1.0 Alpha: UI/UX Migration Specification

*Reference: Orion Store (`Orion-Store-main.zip`, Compose BOM 2026.09.00). Target: LoBBY (`Local-Bridge-0.5.50-alpha.zip`). Prepared for an implementing coding agent. No LoBBY source was modified and no Orion code, asset or animation is reproduced. Items marked **\[UNVERIFIED\]** could not be confirmed from the supplied source.*

## 1. Executive summary

**What was actually inspected.** Both zips were extracted and read: all of LoBBY's Kotlin (`:app`, `:shared`, `:desktopApp`), build files and status docs, and Orion's `ui/Theme.kt`, `ui/Common.kt`, `ui/Root.kt`, `ui/Settings.kt`, `ui/Palettes.kt`, `platform/Sounds.kt`, the haptic code in `ui/MainViewModel.kt`, `ARCHITECTURE.md`, build files and drawables. Not inspected in depth: Orion's `Detail.kt`, `StoreScreen.kt`, `OrbitScreen.kt`, `Games.kt`, `Pixel.kt`, `Community.kt`, `About.kt`, and LoBBY's native transfer client/server internals (read only through `IMPLEMENTATION_STATUS.md`, models and call sites).

**Six findings that change the brief's assumptions. Read these first.**

1. **Orion has no animated SVG illustrations.** The SVGs in Orion's `/assets` are README banners, dividers and feature icons. The only animated vector asset in the app is `res/drawable/ic_splash_animated.xml`, an Android `AnimatedVectorDrawable` for the system splash (900 ms, five targets). Everything else that moves is procedural Compose: shape morphs, spinning decorative shapes, wavy progress, springs. There is no Lottie and no SVG runtime. The brief's "animated SVG" requirement therefore cannot be met by copying Orion's approach. Section 4 specifies the right replacement: Canvas/`Path`-driven vector illustrations authored for LoBBY.
2. **Orion is Android-only Jetpack Compose, not Compose Multiplatform.** Its look depends on `androidx.compose.material3:material3:1.5.0-beta01` Expressive APIs (`MaterialExpressiveTheme`, `MotionScheme.expressive()`, `MaterialShapes`, `LoadingIndicator`, wavy progress indicators, `SegmentedListItem`, `ButtonDefaults.shapes()`) and `androidx.graphics.shapes.Morph`. LoBBY's `:shared` module uses Compose Multiplatform **1.7.3** with Kotlin 2.0.21. Whether those Expressive APIs are available in that CMP release is **\[UNVERIFIED\]** and very likely they are not. **Decision: do not depend on them.** Re-create the motion tokens, shapes and indicators in `:shared` using only `androidx.compose.animation.core` and `Canvas`.
3. **LoBBY is already a KMP project, but only the scaffolding is shared.** `:shared` has `androidTarget`, `desktop` (JVM), and `iosX64/iosArm64/iosSimulatorArm64` targets. However the entire Home, Send, Settings and Inbox UI (about 1,750 lines) lives inline in `setContent {}` inside `app/src/main/java/app/localbridge/MainActivity.kt`, mixing Compose with `SharedPreferences`, `NsdManager`, SAF pickers and server polling. The iOS and desktop targets render only `LobbySharedScaffold`, a placeholder card, with empty `LobbyDiscoveryPort`/`HistoryStorePort`/`WebdavInterfacePort` stubs. **A UI extraction phase is a prerequisite for any redesign** (see Phase 0, section 16).
4. **LoBBY has no light theme.** `LobbyExpressiveTheme` applies a single `ObsidianDarkColors` scheme. There is no theme setting, no dynamic colour and no reduced-motion setting. The brief's "Light / Dark / System" and "Dynamic colours" are net-new work.
5. **LoBBY has no sound, haptics, vector illustration or SVG machinery at all.** Grep for haptic, vibrator, SoundPool, MediaPlayer, ToneGenerator, Lottie and SVG rendering returned nothing in app code. These are greenfield. Orion's implementations are real and worth studying (section 7), but LoBBY must author its own sounds.
6. **Orion's sound assets are absent from the zip.** `Sounds.kt` references 18 raw WAV files, but `res/raw` does not exist in the supplied archive and no `.wav/.ogg/.mp3` file is present. Whether they exist upstream is **\[UNVERIFIED\]**. It does not matter for LoBBY, since assets must be independently authored.

**Design direction in one paragraph.** Keep LoBBY's Manrope + JetBrains Mono typography and Phosphor icons exactly. Adopt Orion's *structure*: spring-driven press squash on every tappable surface, segmented grouped rows with morphing corners, tonal-coloured settings hub with category pages, circular theme reveal, staggered first-screen reveal, bottom-sheet pattern with animated close, and a Disable-Animations scheme that swaps all springs for `snap()`. Then build LoBBY's own identity on top: a discovery-centred Home, original water-droplet send sequence, and optional proximity initiation.

## 2. Orion Store design-system analysis

### 2.1 Colour and theme architecture (verified)

- **Four themes**: light, dark, dusk, OLED, plus *system* (follows OS unless OLED is on). Selection logic is in `OrionTheme` (`ui/Theme.kt`).
- **Palettes are generated**, not hand-tuned: `ui/Palettes.kt` is emitted by `tools/gen-scheme.mjs` from material-color-utilities (spec 2025, tonal spot). Each `Palette` holds four `ColorScheme`s. There are 14 palettes plus a user palette maker.
- **Default Orion palette** (indigo with acid-lime tertiary). Light: primary `#4C4ECD`, background/surface `#FCF8FE`, surfaceContainer `#F0ECF6`, High `#EAE7F1`, Highest `#E4E1ED`. Dark: primary `#C0C1FF`, background `#0E0E12`, surfaceContainerLow `#131318`, surfaceContainer `#191920`, High `#1F1F26`, Highest `#25252E`, outline `#76747F`.
- **Dusk** is a softer dark: dark scheme with background `#1E1E2E` and containers lifted toward onSurface. For Material You it is synthesised by lerping surfaces 5–10 % toward `onSurface` (`ColorScheme.dusk()`).
- **OLED**: surfaces pure black; `surfaceContainerLow` ≈ `#0E0E12`; containers `#151519`/`#1B1B20`/`#242328`.
- **Dynamic colour**: used when `materialYouEnabled && SDK >= 31` through `dynamicLightColorScheme/dynamicDarkColorScheme`, then post-processed for OLED/dusk. Status bar and navigation bar icon appearance follow *Orion's* resolved theme, not the system's (fixes dark-on-dark icons).
- **Semantic accents** (`Safe #10B981`, `Caution #F59E0B`) are fixed colours outside the scheme.
- **Tonal pairs**: `tonal(c)` derives a pastel container plus legible foreground from any accent, so fixed hues read as M3 tonal pairs in light and dark. Used for settings categories and icon chips.

### 2.2 Surface hierarchy (verified from usage)

| Role | Token |
| --- | --- |
| Screen background | `surface` |
| Grouped list rows | `surfaceContainer` (settings) / `surfaceContainerHigh` (`GroupItem`, `Selectable`) |
| Bottom sheets | `surfaceContainerLow` |
| Navigation bar | `surfaceContainer` (`Color.Black` in OLED) |
| Selected row | `secondaryContainer` (`GroupItem`) or `primaryContainer` (`Selectable`) |
| Empty-state blob | `surfaceContainerHigh` |
| Info callouts | `tonal(accent)` container/foreground |

Orion uses **no borders and almost no elevation**: separation comes from tonal steps. The nav bar uses a shadow only in the wide/floating variant. This is the biggest visual difference from LoBBY, whose cards carry a 1 dp `outline` border at 30–65 % alpha plus tonal elevation.

### 2.3 Shapes and spacing (verified)

- **Radius scale** (`ARCHITECTURE.md`): 4, 8, 12, 16, 20, 28, full. Abstract `MaterialShapes` polygons are restricted to icons, avatars and hero art.
- **Segmented groups**: `ARCHITECTURE.md` says 24 dp outer / 4 dp inner / 2 dp gaps, but the code (`GroupItem`, `rowShape`) uses **20 dp outer / 4 dp inner**, with `bottom = 2.dp` padding as the gap; the settings `Section` clips its column to **28 dp** with 2 dp spacing. **The code is authoritative**: use 20/4/2 for list groups and 28 for a whole section container. Selected rows morph to fully round corners (20 dp both ends).
- **Selectable cards** animate radius 16 dp → 28 dp when selected.
- **Sheet**: `sheetMaxWidth` 640 dp; skip partial expansion; edge-to-edge.
- **Content width**: `readableWidth()` caps at 840 dp; `WidthClass` COMPACT < 600, MEDIUM < 840, EXPANDED ≥ 840.
- **Component dimensions seen**: CTA button uses M3E Medium (56 dp) height; Quick tile 76 dp tall; settings category glyph chip 44 dp; settings page hero icon 72 dp; empty-state blob 96 dp with 40 dp icon and 64 dp vertical padding; progress badge on icons 36 % of icon size clamped 16–28 dp; nav icon button 44 dp.
- **Typography** (reference only, do not adopt): Orion uses *Emphasized* M3E text styles for headlines, selected states and primary actions only, and supports user font scale 0.80–1.35.

### 2.4 Background treatments

Settings category pages open on a **tinted hero**: a vertical gradient from `tonal(accent).bg` to `surface`, with an oversized decorative `MaterialShapes` polygon (260 dp, 8 % alpha, offset off-corner, rotating once per 40 s) and a smaller one behind the 72 dp icon (18 s). Hub tiles ("Bento") place a 168 dp (120 dp compact) polygon at 10 % alpha anchored bottom-right and bleeding 36 dp off-tile. Posters and category cards take scheme container colours so they follow Material You.

## 3. Orion component inventory

Each row: appearance → interaction/animation → LoBBY equivalent. Dimensions are from code unless noted.

| Orion component (file) | Appearance and behaviour | LoBBY equivalent |
| --- | --- | --- |
| `Modifier.springClick` (`Common.kt`) | Wraps every tappable card. Press scales to **0.94** with `fastSpatialSpec`; clips to the shape; ripple; fires haptic `SELECTION` plus click sound on tap. D-pad focus draws a 3 dp primary ring and lifts to 1.04 (TV only). Skips scale when `calm`. | Replace `BouncyCard` press logic (0.975 scale, corner −7 dp) with a shared `Modifier.lobbyPressable`. Keep corner morph. |
| `Modifier.reveal(index)` | First 9 items only: alpha 0→1 and translationY 28 dp→0 with `slowSpatialSpec`, delayed 45 ms × index, once per item (`rememberSaveable`). Items below the fold appear instantly so flinging never shows sliding rows. | `Modifier.lobbyReveal` on Home sections and device cards. |
| `GroupItem` / `rowShape` | Segmented list rows: 20 dp outer, 4 dp inner corners; selected row morphs to round corners and `secondaryContainer`. Corner animation uses `fastSpatialSpec`. | New `LobbyGroupItem`, used by Settings, history, file list. |
| Settings `Section` | Title (`titleSmallEmphasized`, accent-tinted) over a column clipped to 28 dp with 2 dp row gaps. | New `SettingsSection`. |
| `SRow` | `ListItem` with 4 dp clip, `surfaceContainer`, leading `TonalIcon`, optional trailing. | `SettingsRow`. |
| `Toggle` | `SRow` + `Switch` whose thumb shows a check or close glyph; whole row is clickable; `haptic(SELECTION)` on change. | `SettingsToggle` (thumb icons from Phosphor). |
| `Selectable` | Full-width card radius 16→28 on select, `primaryContainer`, trailing check-circle or chevron. | Replaces `SegmentedOptionCard` in `SharedUiComponents.kt`. |
| `InfoCard` | 4 dp radius, `tonal(accent)` background, 20 dp icon, title + body at 85 % alpha, optional action. | `SettingsInfoCard`. |
| `QuickTile` | 76 dp tall. Off = 20 dp radius `surfaceContainerHigh`; on = 36 dp radius `primary` (pill). Icon bounces from 0.6→1 whenever state flips. Appears in a Quick Settings sheet. | `QuickToggleTile` for Sounds / Haptics / Visible / Reduced motion. |
| `Bento` hub tile | Tonal tile with 44 dp shape-masked icon chip, `titleLargeEmphasized` title, description, rotating bleeding shape; opens a category page. | `SettingsHubTile`. |
| Settings `Page` | Full-height scroll, tinted gradient hero, rotating shapes, `displaySmallEmphasized` title, `reveal(1)` content, footer tip. | `SettingsCategoryPage`. |
| `OrionSheet` | `ModalBottomSheet`, skip-partial, `surfaceContainerLow`, 640 dp max width. `LocalSheetClose` lets in-sheet buttons slide the sheet down *before* calling `onDismiss`. | `LobbySheet` in `:shared` (Material3 `ModalBottomSheet` exists in CMP, **\[UNVERIFIED\]** for 1.7.3 on iOS gesture behaviour). |
| `SheetTitle` | 44 dp `Cookie6Sided` `primaryContainer` icon chip + `headlineSmallEmphasized` title. | `SheetHeader` (chip shape is LoBBY-authored). |
| `CtaButton` | Full-width M3E Medium button (56 dp), icon + label, `loading` swaps icon for `LoadingIndicator`; tonal variant. | `LobbyPrimaryButton`; keeps `ReactiveIconPill`'s icon tilt. |
| `EmptyState` | 96 dp morphed blob, 40 dp icon, `titleMediumEmphasized`, body, 64 dp vertical padding. | `LobbyEmptyState` + an illustrated variant (section 9). |
| `SectionTitle` | `titleLargeEmphasized`, optional subtitle and tonal "see all" icon button. | Replaces `SectionLabel` caps for major sections; keep caps label for eyebrow. |
| `AppIcon(state=true)` | Install state *on the icon*: icon insets to 20 %, corners 24→50 % round, wavy circular progress ring around it, cut-out corner badge. | Pattern reused for `DeviceAvatar` connection state (section 11). |
| Navigation (`Root.kt`) | Floating pill docks or classic `NavigationBar` (`surfaceContainer`), optional second dock reached by swipe; nav icon pop. | Keep LoBBY's `ExpressiveNavBar`; align press/pop motion only. |
| `ThemeReveal` | See section 5. | `ThemeReveal` (Android + desktop; iOS fallback crossfade). |
| Loading | `LoadingIndicator` (M3E morphing shape, sizes 24–140 dp), `LinearWavyProgressIndicator`, `CircularWavyProgressIndicator`. No skeleton/shimmer code was found. | LoBBY already has `WavyProgressBar`; add an authored `LobbyLoadingBlob`. |
| Tooltips, dialogs | **\[UNVERIFIED\]**: not inspected beyond sheets; Orion routes most choices through sheets. | Use sheets; keep existing `AlertDialog`s where they exist. |

## 4. Animated SVG and illustration inventory

### 4.1 What Orion really has (verified)

| # | Asset | Where | Behaviour | Type |
| --- | --- | --- | --- | --- |
| A1 | Splash: cookie blob + triangle, circle, square, "re" | `res/drawable/ic_splash_animated.xml`, system splash on Android 12+ | One-shot, 900 ms. Blob: scale 0.2→1 with overshoot interpolator over 0→55 %, rotation −120°→0° with fast-out-slow-in over 0→90 %. Triangle/circle/square pop in on staggered keyframes (triangle holds at 0 until 30 %). Older Android draws static `ic_splash`. | `AnimatedVectorDrawable` (Android only) |
| A2 | Rotating decorative shapes | `Spinner` in `Settings.kt` | Infinite linear rotation, 18 s / 24 s / 40 s periods; frozen when `calm`. | Procedural Compose |
| A3 | `MorphBlob` hero | `Common.kt` | Morphs between `RoundedPolygon`s using `slowSpatialSpec` and a quarter-turn per step. Used by tutorial and quest hero cards. | Procedural |
| A4 | Wavy progress / loading | Material 1.5.0-beta01 | Library widgets. | Library |
| A5 | Pixel pull-to-refresh characters, Dino game | `Pixel.kt`, `PixelGrids.kt`, `Games.kt` | Not inspected in depth. | **\[UNVERIFIED\]** |
| A6 | README marketing SVGs (`m3-hero`, `shape-*`, `feature-*`) | `/assets` | Static banners, not in-app. | Static |

**Not found anywhere:** Lottie, `rememberAnimatedVectorPainter` usage, SVG decoding for illustrations (Coil is used for network icons and DiceBear avatars requested as PNG), per-screen animated illustrations for empty/loading states.

### 4.2 Consequence for LoBBY

Because Orion offers no illustration set to mirror, LoBBY's illustrations are **original work**, built as vector paths driven by Compose animation state. Rationale: `AnimatedVectorDrawable` is Android-only; Compose Multiplatform 1.7.3 has no cross-platform SVG/Lottie runtime **\[UNVERIFIED\]** and adding one would be a new dependency across three targets. A `Canvas` + `Path` approach runs identically on Android, iOS and desktop, themes with `MaterialTheme.colorScheme`, honours reduced motion, and can react to live state.

### 4.3 LoBBY illustration inventory (new)

| ID | Name | Screen | Depicts | Trigger and timing | Loop | Theming | Reacts to |
| --- | --- | --- | --- | --- | --- | --- | --- |
| I1 | **Pond Radar** | Home hero | A calm pool with concentric rings; device avatars float on it | Rings expand continuously while discovery runs: one ring per 1.8 s, radius 0→100 %, alpha .35→0 | Loop while scanning; stops when discovery stops | Rings `primary`, water `primaryContainer` at low alpha | Discovery on/off, device count (ring tint pulses once on a new device) |
| I2 | **Idle Pond** | Home when LoBBY is off | Flat water, a single droplet hanging | Droplet breathes (scale 1↔1.04, 3 s) | Loop | `onSurfaceVariant` | Turn-on tap starts Pond Radar with a drop falling in |
| I3 | **Lonely Pond** | Home, scanning, 0 devices after 8 s | Radar plus a small "?" ripple | Fade-in after 8 s | Loop | tokens | Appears only if scanning continues |
| I4 | **Drop Handoff** | Send/connect | See section 11 (A1) | Time-boxed then state-driven | Once per send | tokens | Real connection state |
| I5 | **Inbox Ripple** | Incoming transfer card | One ripple emanates from the sender avatar | 1 per 2.4 s while pending | Loop until decided | `tertiary` | Accept/decline |
| I6 | **Settled Drop** | History empty state | A drop resting on still water | Single 600 ms settle on entry | Once | tokens | None |
| I7 | **Fracture** | Failure | Droplet splits into three beads and sinks | 500 ms | Once | `error` | Failure event |
| I8 | **Splash** | App launch (Android 12+) | Optional | Android splash animated vector; only if time permits | Once | Platform | None |

All illustrations are driven by a single `rememberLobbyClock()` frame clock (section 11) and are skipped when animations are Off or the setting is Reduced (static first frame shown).

## 5. Motion and interaction analysis

### 5.1 Motion system (verified)

Orion installs `MotionScheme.expressive()` through `MaterialExpressiveTheme` and picks specs by *role*, never raw numbers: **spatial** specs for anything that moves or changes shape, **effects** specs for colour and alpha, each in fast/default/slow. The spring parameters inside `expressive()` are library internals. The M3 Expressive token values I recall are fast spatial ≈ damping 0.6 / stiffness 800, default spatial 0.8 / 380, slow spatial 0.8 / 200, and effects damping 1.0 with stiffness ≈ 3800 / 1600 / 800 for fast/default/slow. **\[UNVERIFIED against the library in the zip.\]** LoBBY should define its own `LobbyMotion` starting from these values and tune by eye.

**Disable Animations**: `InstantMotion : MotionScheme` returns `snap()` for all six specs. `Settings.calm = disableAnimations || perf == "lite"`, where `perf` auto-resolves to `lite` on low-end devices (`Device.lowEnd`). Every optional animation (`springClick` squash, `reveal`, `Spinner`, icon inset/round, `ThemeReveal`) checks `calm` and bails out.

### 5.2 Transitions (verified in `Root.kt`)

| Transition | Spec |
| --- | --- |
| Top-level screen | `AnimatedContent`, `fadeIn() togetherWith fadeOut()` |
| Tab switch | enter `fadeIn(effects) + scaleIn(effects, 0.98)`, exit `fadeOut(fastEffects)` |
| App detail overlay | enter `fadeIn + scaleIn(spatial, 0.92)`, exit `fadeOut + scaleOut(0.94)`, plus a **shared-element icon hand-off** between card and detail (`SharedTransitionLayout`, key `"{from}\|{appId}"`) |
| Settings overlay | `slideInHorizontally { it/3 } + fadeIn`, mirrored out |
| Guide overlay | `slideInVertically { it/4 } + fadeIn` |
| AI chat overlay | `slideInVertically(defaultSpatial) { it/5 } + fadeIn` |
| Dock A↔B swap | horizontal slide ± width/2 with `defaultSpatial` + `fastEffects` fade; indicator dots 16 dp (active) / 5 dp by 4 dp |
| Cleanup pill | `scaleIn + fadeIn` / `scaleOut + fadeOut` |
| Sheets | Material sheet; `LocalSheetClose` runs the hide animation first |
| Theme change | **Circular reveal** (below) |

LoBBY's only page transition today is one `AnimatedContent` (fade + `slideInVertically` of 1/24 height, low-bounce spring) over string page ids, with no shared elements and no back stack.

### 5.3 Notable micro-interactions (verified)

- **Circular theme reveal** (`ThemeReveal`): captures a bitmap of the window (120 ms timeout), applies the new theme underneath, then draws the old bitmap with an expanding circular hole centred on the tap point. Radius = progress × hypot(w,h) × 1.05, animated with `slowEffectsSpec`. Instant when `calm`. The capture is Android-specific (`View` → bitmap).
- **State on the icon**: icon insets to 20 %, corner radius 24→50 %, wavy ring appears, badge pops bottom-right with a surface-coloured cut-out ring.
- **Quick tile**: icon bounce 0.6→1 on each state flip, radius 20→36 dp.
- **Haptic + sound coupling**: every `springClick` fires `haptic(SELECTION)`, which also plays the click sound.
- **Scroll sounds**: horizontal rows and pagers tick once per \~120 dp of manual scroll (`HorizontalScrollSound`, `horizontalStepScrollSound`).
- **Hero auto-advance with parallax** and **numbered Spotlight** live in `StoreScreen.kt` **\[UNVERIFIED in detail\]**.

## 6. Settings architecture analysis

### 6.1 Organisation (verified, `ui/Settings.kt`, 2,205 lines)

Settings is an overlay (`Overlay.SETTINGS`) with its own back-stack key `vm.settingsMenu` (`"none"` = hub). Two levels:

1. **Hub**: a bento grid of category tiles in `HUB_ORDER` `[queue, visuals, network, storage, orbit, sounds, installer, identity, interface]` plus a full-width Developer strip (unlocked by tapping the title 7×). Each tile has its own accent colour and `MaterialShapes` polygon; badges show counts. A tile tap sets `vm.settingsMenu = id` (Downloads opens an overlay instead).
2. **Category page** (`Page`): tinted hero, then `Section`s of rows. Notable blocks: `visuals` (theme, palette, font, font size, language, layout, nav dock, perf mode, animations, haptics, sound shortcut), `sounds` (master, volume, 21 per-event cues), `storage`, `network`, `identity` (backup/restore through the system document picker), `developer`.

Secondary choices open as **sheets** (`LanguageSheet`, `FontSizeSheet`, `FontSheet`, `InstallerSheet`, `ScannerSheet`, `DoubleDockSheet`, `QuickTilesSheet`).

### 6.2 Row patterns

`Toggle` (switch with check/close thumb), `SRow` + `Chevron(meta)` for navigation with a right-aligned tinted meta value, `Selectable` for one-of-N, `ToggleButton` groups for short enums (perf mode), `Slider` with `steps = 19` for volume (5 % steps), `InfoCard` for explanations, `PageFooter` for per-category tips.

### 6.3 Persistence and feedback

- `Store.settings` is a `Persisted<T>` over an `AtomicFile` JSON blob (`data/Stores.kt`). Every change goes through `vm.set { it.copy(...) }`. Identity export/import (`identityExport`, `identityImport`, `mergeIdentity`) round-trips settings including `hapticEnabled`, `disableAnimations`, `perfMode`.
- **Immediate apply, no confirm** for toggles, with click + haptic. Destructive actions confirm and use `H.WARNING`.
- **Previews**: enabling Sounds plays a sample immediately (`preview = true` bypasses per-event gating). Dragging the volume plays `VOLUME_ADJUST` at each 5 % step and a final preview on release.
- Quick tiles for Haptics, Sounds, No-animations and theme cycling expose the most-used toggles in a sheet.

## 7. Sound and haptics analysis

### 7.1 Sound engine (verified, `platform/Sounds.kt`)

- `SoundPool` with `maxStreams = 4`; `AudioAttributes` usage `USAGE_ASSISTANCE_SONIFICATION`, content type sonification.
- 24 `SoundEvent`s mapped onto 18 raw resource names (several events share a clip). Preloaded once off the main thread on two single-thread executors (loader; max-priority player).
- **Gating**: master `soundEnabled`; one boolean per event; `soundVolume` 0–1. Volume ≤ 0.01 returns early. Gain = `volume^1.4`.
- **Per-event debounce**: click 95 ms, dial tick 45, volume adjust 65, screenshot-scroll 130, recommended-scroll 140, card-row-scroll 115, everything else 160. Implemented with compare-and-set on a timestamp array.
- **Click suppression**: any non-click, non-scroll sound suppresses CLICK for 150 ms so a tap click does not mask the meaningful sound.
- **Stream policy**: click/tick reuse and stop the active click stream (priority 1); other sounds are priority 2 and cut the click stream.
- Robolectric-safe (no-op under the test fingerprint).

### 7.2 Haptics (verified, `MainViewModel.kt`)

- Seven semantic types: `LIGHT, MEDIUM, HEAVY, SELECTION, SUCCESS, WARNING, ERROR`.
- Implemented as **explicit-amplitude `VibrationEffect.createWaveform`**, deliberately not predefined effects or `performHapticFeedback`, because (per the code comment) some actuators and a disabled system touch-feedback setting silence those. Single-pulse types last roughly 30–60 ms at amplitudes \~110–255. Success is two pulses (strong then softer), warning two equally strong pulses, error a soft then a strong pulse. Pre-API 26 falls back to a plain duration.
- Runs on a dedicated daemon thread; `SELECTION`/`LIGHT` are debounced to ≥ 40 ms apart.
- **There is exactly one haptic setting: `hapticEnabled`.** No intensity control, no per-category toggles. The brief's "haptic intensity where supported" and category toggles are LoBBY additions, not an Orion feature.
- `LIGHT`/`SELECTION` also play the click sound unless `click = false`.

### 7.3 Sound events by purpose (Orion)

UI feedback (click, dial tick, dock swipes, pull refresh, search, three scroll ticks), state (download start/end, update available, install, install blocked, uninstall, APK delete), social (wishlist, orbit add, submit, leaderboard), AI (send/receive/error, sharing clips). This is the model for LoBBY's transfer-centred event list in section 12.

## 8. LoBBY existing architecture audit

### 8.1 Modules and stack (verified)

| Module | Role | Key facts |
| --- | --- | --- |
| `:app` (`app.localbridge`) | Android application | AGP 8.7.3, Kotlin 2.0.21, minSdk 26, targetSdk/compileSdk 35, Java 17. Compose via BOM 2025.01.00, `activity-compose 1.10.0`, NanoHTTPD 2.3.1, ZXing 3.5.3, `phosphor-icon 1.0.0`. Depends on `:shared`. Sets `FLAG_KEEP_SCREEN_ON` always. |
| `:shared` (`app.localbridge.shared`) | KMP library | Targets android, `desktop` JVM, iosX64/iosArm64/iosSimulatorArm64 (static framework `LoBBYShared`). `org.jetbrains.compose` **1.7.3**: runtime, foundation, material3, components.resources. Public `Res` class in `app.localbridge.shared.resources`. |
| `:desktopApp` | Desktop launcher | `Main.kt` opens a `Window` hosting `LobbySharedScaffold("Desktop")`. |
| `WebDAV-UI/` | Browser compatibility UI | Tailwind + `src/interfaces/default/index.html`, served by `LocalBridgeServer`. Must keep working unchanged. |

`:shared/commonMain` holds `PlatformContracts.kt` (`LobbyDiscoveryPort`, `HistoryStorePort`, `WebdavInterfacePort`), `SharedModels.kt`, `SharedFormatting.kt`, `SharedUiComponents.kt` (theme + components), `SharedScreens.kt` (profile/progress selectors, `SharedInfoPage`), `SharedAppShell.kt` (placeholder). Also `iosMain/MainViewController.kt` and `desktopMain/DesktopPorts.kt` (empty stub ports). Tests: `SharedContractsTest`, `SharedFormattingTest`.

### 8.2 Design system today (verified)

- **Theme**: `LobbyExpressiveTheme` = `ObsidianDarkColors` (primary `#5B7CFA`, background `#0B0D12`, surface `#131720`, surfaceContainer `#191F2C`, High `#222A3A`, outline `#2B3548`, tertiary mint `#4CD4A9`, error `#FF6B6B`) + `ExpressiveShapes` (14/20/26/32 dp). **Dark only.**
- **Typography**: Manrope variable (`manrope_wght.ttf`) on every M3 slot; JetBrains Mono (regular, medium) for IPs, speeds, ETA. Font files exist in both `app/src/main/res/font` and `shared/src/commonMain/composeResources/font`. **Keep exactly.**
- **Icons**: Phosphor (`PhosphorIcons.Bold/Regular/Fill`). **Keep exactly.** Nav uses Regular inactive, Fill/Bold active.
- **Components** (`SharedUiComponents.kt`): `SectionLabel` (11 sp caps, 1.2 sp tracking); `ExpressiveBeacon` (broadcast icon + pulsing ring, 1.6 s); `StatusPill`; `BouncyCard` (press 0.975, corner −7 dp, selected +4 dp, 1 dp outline border); `ExpressiveProgressBar` with four styles (`WORMY_LINE`, `SMOOTH_PILL`, `SEGMENTED`, `PULSE_TRACK`) on a no-bounce spring; `WavyProgressBar` (4 dp stroke, 2.5 dp amplitude, 22 dp wavelength, 1.1 s phase loop); `DeviceAvatar` (42 dp letter tile with 15 dp corners, 3-colour hash palette, trusted shield badge); `ReactiveIconPill` (0.94 press, −10° icon tilt); `SettingsAccordion` (caret 180°, low-bounce `expandVertically`); `ExpressiveNavBar` (floating 34 dp pill, raised centre Send tab at 1.06 scale using `ArrowsDownUp`).

### 8.3 Screens (all inline in `MainActivity.kt` `setContent`; page state is a string)

| Page id | Contents today | Notes |
| --- | --- | --- |
| `home` | Title + LIVE/IDLE pill; animated Pairing-requests card; Incoming-transfers card (Accept/Decline, per-file progress); one large card: **This device** (headline, status, URL chip, QR, Copy link, Turn on/off, Send files), divider, **Nearby devices** list (avatar, name, trusted/host, "Send →"); Received & History card with unseen dot | Reads like a stack of settings cards, not a discovery experience |
| `send` | Files card (picker, list, remove); live transfer card (percent, bytes, current file, per-file bars, speed, ETA); Send-to list; Pair button; Send/Cancel; browser fallback; embedded history list with open/share/delete and Clear all | History is an expandable block (`historyExpandedInSend`) |
| `inbox` | Alias that opens `send` with history expanded |  |
| `settings` | Accordions: Transfer performance & tuning (profile selector, 5 sliders, 2 switches); Progress bar style; Receiving & device trust (2 switches, trusted peers rename/revoke); Storage & website setup; Help, diagnostics & about | Reorganised in section 12 |
| `about`, `help` | `SharedInfoPage` (already shared) | Reuse and restyle |

Dialogs/state vars: `folderDialog`, `qrDialog`, `webviewDialog`, `renamePeer`.

### 8.4 State, persistence and platform glue (verified)

- \~60 `remember { mutableStateOf }` vars live inside `setContent`. A `LaunchedEffect` **polls every 250 ms** while the server runs: pending transfers, pairing requests, `TransferHistoryStore.load` (a SharedPreferences read) and unseen flags. `LobbyServerService.uiListener` bumps `serverRevision`.
- Preferences are three `SharedPreferences` files: `localbridge` (`shared_uri`, `website_uri`, `share_path`, `progress_bar_style`, `all_files_mode`, `file_root`), `lobby_security` (`auto_accept_trusted`, `receive_without_confirmation`), `lobby_performance` (profile + tuning via `TransferPerformance`). **These key names must be preserved.**
- **Discovery**: `LobbyDiscovery : LobbyDiscoveryPort` over `NsdManager`, service type `_lobby._tcp.`, TXT attributes **only `path` and `id`**. `DiscoveredDevice(name, host, port, sharePath, deviceId)` has **no platform or model field**, so platform-specific identification needs a new, backward-compatible TXT key. Names are prefixed `LoBBY-`.
- **Identity/pairing**: `LobbyIdentity` (Android Keystore P-256), six-digit code, `TrustedPeer` store, auto-accept flag. **Transfer**: `NativeTransferClient`, `TransferCrypto` (AES-GCM, ECDH, HMAC), `TransferPerformance` profiles, `LocalBridgeServer` (1,443 lines). `TransferProgress` carries bytes, speed, ETA, per-file lists, `finished`, `error`.
- **Transfer status is stringly typed.** Sender-side `TransferProgress.status` values seen are `"Sending"` and `"Transfer complete"` (with `finished = true`), and an error message string with `error` set. Receiver-side server states are `pending`, `accepted`, `declined`, `failed`, `completed`. There is no enum for "connecting" or "waiting for acceptance". Any further sender phases are **\[UNVERIFIED\]**; the implementer must trace `NativeTransferClient.startTransfer` and the `transferStatus` strings in `MainActivity` before defining a UI phase enum.
- **History is receive-only.** `TransferHistoryStore` (SharedPreferences file `lobby_transfer_history`, JSON, newest first, capped at 200) is written only from `LocalBridgeServer.kt` (receiver). `NativeTransferClient` never calls `add`. `TransferHistoryEntry(id, name, sender, size, mimeType, timestamp, status, uri)` has **no direction field**. The brief's "Sent files" history therefore needs a new write path and an optional `dir` key (default = received) so existing entries still load.
- **Android-only today**: Keystore, NSD, foreground service, notifications, SAF/All-Files access, Share Sheet intake, `FileProvider`.
- **Absent**: light theme; theme/animation/haptic/sound settings; back stack or shared-element machinery; illustrations; iOS/desktop implementations (README: iOS, Windows and Linux are not in this build).

### 8.5 Redesign / preserve / extend map

| Area | Action |
| --- | --- |
| `LobbyExpressiveTheme`, `BouncyCard`, `ExpressiveNavBar` | **Redesign in place** (keep names/signatures where practical) |
| `ExpressiveProgressBar` styles, `WavyProgressBar` | **Preserve** and extend |
| `DeviceAvatar`, `StatusPill`, `ExpressiveBeacon` | **Extend** (platform badge, connection ring) |
| Home, Send, Settings composables in `MainActivity.kt` | **Extract** into `:shared`, then redesign |
| `SharedInfoPage`, Help/About | **Preserve**; restyle via new components |
| Discovery, pairing, transfer, server, WebDAV UI, history store, SAF, notifications, foreground service | **Preserve unchanged** behind the new UI |
| `LobbyDiscoveryPort` | **Extend** with a platform TXT key and a proximity capability port |

## 9. Screen-by-screen redesign specification

Every item lists **Priority**, **Existing files**, **New files** (proposed names under `shared/src/commonMain/kotlin/app/localbridge/shared/`), changes, behaviour, visuals, animation (IDs refer to section 11), platform notes, dependencies and acceptance. Typography (Manrope, JetBrains Mono) and Phosphor icons are untouched everywhere.

### S0. Navigation and routing

- **Priority**: Critical. **Existing**: `MainActivity.kt` (`var page` string, `AnimatedContent`), `ExpressiveNavBar` in `SharedUiComponents.kt`. **New**: `nav/LobbyRoute.kt`, `nav/LobbyNavigator.kt`.
- Replace the string `page` with a sealed `LobbyRoute` (`Home`, `Send`, `Transfer(id)`, `History`, `Settings`, `SettingsCategory(id)`, `About`, `Help`) and a simple back stack held in a `LobbyNavigator`. Keep the existing string ids as an adapter so notification intents (`lobby_open_inbox`, `lobby_transfer_id`) and the Share Sheet path still land on the right screen.
- Keep the three-tab floating `ExpressiveNavBar` (Home, raised Send, Settings). Align its press and icon-pop motion with A-01 only.
- Transitions: tab switch = `fadeIn(effects) + scaleIn(0.98)` / `fadeOut(fastEffects)`; push (Transfer, SettingsCategory, History) = `slideInHorizontally { it/3 } + fadeIn` and the mirror for pop (same pattern as Orion's Settings overlay); sheets use `LobbySheet`.
- Platform: Android `BackHandler` in `:app`; iOS edge-swipe back is **\[UNVERIFIED\]** in CMP 1.7.3, so provide an explicit on-screen back control; desktop Esc key.
- **Acceptance**: every existing entry point (notification tap, Share Sheet intake, cold start) opens the same screen as before; Back pops one level; nav bar selection matches the route.

### S1. Home: discovery-centred (replaces the `home` block)

- **Priority**: Critical. **Existing**: `MainActivity.kt` home block, `StatusPill`, `ExpressiveBeacon`, `DeviceAvatar`. **New**: `home/HomeScreen.kt`, `home/HomeState.kt`, `home/PondRadar.kt`, `home/NearbyNode.kt`, `home/RecentStrip.kt`, `home/NeedsAttention.kt`.
- **Layout, top to bottom (phone)**:
  1. Header: "LoBBY" (existing 32 sp ExtraBold) + `StatusPill` LIVE/IDLE.
  2. **Needs attention** stack (only when non-empty): pairing requests and incoming transfers, using the existing `AnimatedVisibility(expandVertically + fadeIn)` pattern, now as `LobbyGroupItem` cards with Accept/Decline. Behaviour unchanged (`decidePairingLocally`, `decideTransferLocally`).
  3. **Pond Radar** hero (I1/I2/I3): full width, height = min(360 dp, 44 % of screen). Centre = this device (`DeviceAvatar` 72 dp, "You"). Nearby devices sit on two orbit bands around it.
  4. **Primary actions row**: *Send files* (primary pill, paper-plane) and *Receive* toggle pill (Turn on / Turn off, mapped 1:1 to the existing start/stop service code, including the All-Files and folder validation that throws today).
  5. **Recent** strip: last 3 history entries as `LobbyGroupItem`s with "See all" opening S7. Unseen dot preserved.
  6. **Browser access** group (collapsed by default): URL chip, QR code, Copy link. All behaviour preserved, moved out of the hero so the screen stops reading like a settings card.
- **Node placement**: deterministic angle from a hash of `deviceId` (fall back to name) so a device keeps its slot across rescans; trusted devices on the inner band (0.55 R), others on the outer (0.82 R). Maximum 6 nodes visible; further devices collapse into a "+N" node that opens a device-list sheet. A list-view toggle is always available (accessibility and 7+ devices).
- **Node content**: `DeviceAvatar` 56 dp, name label (Manrope 12 sp, one line, ellipsis), platform badge and trusted badge, availability dot (see below).
- **Availability indicators**: green-ish `tertiary` dot = resolved and reachable; hollow dot = resolving (NSD found, not yet resolved). Devices are not marked unavailable; they disappear after a 2 s grace once NSD reports `onServiceLost` (prevents flicker).
- **Discovery states** (`DiscoveryUiState`): `Off`, `Starting`, `Scanning(0)`, `Scanning(n)`, `Stalled` (0 devices after 8 s, I3 shows with hint text from the existing Help copy), `Error(reason)` (NSD start failure or missing permission, shown as an info card with a Help action).
- **Platform identification**: add a TXT attribute `plat` (`android | ios | windows | linux | macos`) in `LobbyDiscovery.advertise`, parsed with a strict whitelist like `path` and `id`; absent = `unknown` (older builds) rendering a neutral device icon. Add `val platform: DevicePlatform = UNKNOWN` to `DiscoveredDevice` as a defaulted field. Pick badge glyphs from the Phosphor set already shipped (`com.adamglin:phosphor-icon:1.0.0`); exact icon names to be confirmed at implementation.
- **Animation**: A-05, A-06, A-03 (reveal for sections), A-01 on every tappable.
- **Platform**: all UI in commonMain; discovery stays behind `LobbyDiscoveryPort`; Android keeps `LobbyDiscovery`. iOS Bonjour and desktop mDNS implementations are separate backlog items and are **not** required for the redesign to ship on Android.
- **Dependencies**: C1–C5, C9, C10, section 12 (feedback), extraction (Phase 0).
- **Acceptance**: with no devices, Home shows I2/I1 and zero list rows; a device appearing animates in within 300 ms and keeps its slot after a rescan; Turn on/off, QR, Copy link, Send files and pairing/incoming cards behave exactly as before; 60 fps on a mid-range device with 6 nodes.

### S2. Device selection

- **Priority**: Critical. **Existing**: `selectedDevice`, nearby-list `clickable`, Send-to list in the `send` block. **New**: `home/DeviceSheet.kt`, `send/RecipientPicker.kt`.
- Tapping a node sets `selectedDevice` (existing state, existing semantics: one recipient per transfer). If no files are chosen, open the existing multi-document picker, keeping the status text "Choose files to send to X". If files are already chosen (Share Sheet intake) the droplet sequence starts immediately after a 120 ms selection beat.
- Selection feedback: node avatar corner morph 15 dp → full circle, name label to bold, `H.SELECTION` haptic + `device_select` sound, other nodes dim to 60 %.
- **Multiple devices**: single-recipient in this release. Sending to several devices at once is not in the existing transfer architecture and is out of scope; after completion offer "Send to another device" which reuses the file selection.
- Connection status is shown on the avatar itself (C9 states), never as a separate banner.
- **Acceptance**: tapping a node never starts two transfers; deselecting restores node shape in ≤ 250 ms; list-view selection behaves identically.

### S3. Water-droplet send animation

Fully specified in section 11 (A-08). **Priority**: High.

### S4. Touch-to-share / proximity

- **Priority**: Medium (optional, capability-gated). **Existing**: none. **New**: `PlatformContracts.kt` gains `ProximityPort`; `proximity/ProximityUi.kt`; Android `ProximityAndroid.kt`.
- **Principle**: proximity is an optional *initiation hint*, never a transport and never a trust decision. LoBBY keeps its own discovery, identity, pairing and transfer. No AirDrop or Apple-proprietary protocol is involved. If proximity is unavailable or off, Home works exactly as in S1.
- **Port**: `ProximityPort { val capability: StateFlow<ProximityCapability>; fun start(onHint: (ProximityHint) -> Unit); fun stop() }` with `ProximityCapability = Unsupported(reason) | PermissionNeeded | Off | Ready`. `ProximityHint(deviceId, nonce)` carries only the same `id` format as the mDNS TXT record and a short-lived nonce. It never carries an address or key.
- **Mechanism is a feasibility decision, not assumed.** Candidate mechanisms (NFC reader/HCE, BLE RSSI, UWB) have different cross-platform support, and iOS restrictions on peer-to-peer NFC and background BLE are **\[UNVERIFIED\]** here. Phase 4b is a time-boxed spike that picks one per platform pair; the UX below is mechanism-agnostic.
- **Flow**: (1) capability visible in Settings > Discovery. Default Off; enabling requests the needed permissions. (2) When On and the app is foreground, Home shows a subtle "Hold devices together" chip. (3) A hint arrives: the matching node is looked up in the discovered list; if found it *pulls* toward the hero centre (A-13) with `H.MEDIUM` and a `proximity_detected` sound; if not found within 4 s, show the fallback sheet. (4) Confirmation card: "Send 3 files to Pixel 8?" with Send / Cancel, auto-dismissing after 8 s. (5) Send runs the normal path: pairing (six-digit code) if the peer is not trusted, then transfer request and receiver approval. Proximity never bypasses either.
- **Unsupported peer / fallback sheet**: "Can't see this device on your network yet", with actions Open device list, Share via browser link, Help.
- **Acceptance**: with the capability Off or Unsupported, no proximity UI, permission prompt or background work exists; a hint for an unknown device never starts a transfer; trusted-device auto-accept behaviour is unchanged.

### S5. Sending experience

- **Priority**: Critical. **Existing**: `send` block (files card, live transfer card, Send-to, Pair, Send/Cancel). **New**: `send/SendScreen.kt`, `send/TransferScreen.kt`, `send/FilePreviewStack.kt`, `send/SendPhase.kt`.
- **Send screen** (before sending): file stack preview (up to three overlapped file tiles with MIME glyph, count badge), editable file list as `LobbyGroupItem`s with remove, *Add files* secondary pill, recipient selector (opens S2 sheet), performance profile summary chip (links to Settings), and the primary *Send* button. Browser-fallback link retained ("Open this device in browser instead").
- **Transfer screen** (after Send): header with large avatar (72 dp, C9 state), recipient name + platform; status line driven by `SendPhase`; hero progress using the user's chosen `ProgressBarStyle` (all four styles preserved) with large percent; bytes, speed (JetBrains Mono, `formatSpeed`), ETA (`formatDuration`); collapsible per-file list with individual bars; *Cancel* (existing `transferOperation.cancel()`).
- **Phases**: define `SendPhase { Preparing, Connecting, Pairing, AwaitingAcceptance, Sending, Finalizing, Completed, Declined, Failed, Cancelled }`. Today's sender `TransferProgress.status` is a free string (`"Sending"`, `"Transfer complete"`, error text). Add an optional `phase: SendPhase?` to `TransferProgress` and set it from `NativeTransferClient` and the `MainActivity` status strings; the UI derives phase from `phase` when present and falls back to string matching. The exact set of sender status strings is **\[UNVERIFIED\]** and must be traced before coding.
- **Completion**: ring sweeps to 360°, avatar badge morphs to a check, `SUCCESS` haptic + `transfer_complete` sound; summary line (files, total size, average speed computed in UI); buttons *Done* and *Send more*. History is written (see S7).
- **Failure / retry**: Fracture (A-12), error text from `TransferProgress.error`, `ERROR` haptic/sound, *Retry* re-invokes `startTransfer` with the same payloads and tuning, *Details* expands the raw message.
- **Acceptance**: cancel at every phase leaves no orphan animation and the service state matches; per-file progress matches the old screen's numbers; all four progress styles render; speed/ETA update at least every 500 ms without recomposing the whole screen (read progress in draw phase).

### S6. Receiving experience

- **Priority**: Critical. **Existing**: Incoming-transfers card (home + send), `decideTransferLocally`, notifications (`LobbyNotifications`). **New**: `receive/IncomingSheet.kt`, `receive/ReceivingCard.kt`.
- **Incoming request**: when the app is foregrounded and a request is `pending`, auto-present `IncomingSheet` (`LobbySheet`) while keeping the Home card. Content: sender avatar (platform + trusted badge, I5 ripple), "X wants to send 3 files · 24 MB", first four files as rows (MIME glyph, name, size) with "+N more", sender trust chip (*Trusted* or *Not paired*), **Decline** and **Accept** (56 dp primary). Previews are metadata only; thumbnails are not available before transfer **\[UNVERIFIED that any preview data is sent\]**. No new trust path is added: pairing stays the only way to trust.
- **Auto-accept**: when `autoAcceptTrusted` accepts a request, skip the sheet, show the receiving card with an *Auto-accepted* chip, and fire a light `receive_start` cue.
- **Receiving**: same progress components as sending, per-file bars, speed, ETA. **Completion**: `SUCCESS` cue, card turns into a result row with Open / Share (existing `openHistoryEntry`).
- Notification taps still deep-link to this state.
- **Acceptance**: Accept and Decline call the same functions with identical results; sheet dismissal without choosing does **not** decline (request stays pending in the Home card); background-process-death restoration behaves as today.

### S7. Transfer history

- **Priority**: High. **Existing**: embedded history in `send`, `TransferHistoryStore`, `HistoryStorePort`. **New**: `history/HistoryScreen.kt`, `history/HistoryRow.kt`, `history/HistoryDetailSheet.kt`.
- A dedicated `History` route reached from Home "See all" (and the `inbox` alias). Grouped by day (Today, Yesterday, date) as `LobbyGroupItem`s: MIME glyph tile, file name, counterpart and size line, status chip (`completed`, `failed`, `declined`), time. Tapping opens a detail sheet with metadata, device info, **Open**, **Share**, **Delete** (existing `openHistoryEntry`/`deleteHistoryEntry`). *Clear all* confirms with `H.WARNING`.
- **Sent files**: requires the data work noted in 8.4: write an entry from the sender completion path and add an optional `dir` key (`in`/`out`, default `in`) to the JSON and to `TransferHistoryEntry` as a defaulted field. Until that lands, hide the Sent filter chip. Filter chips: All / Received / Sent.
- Empty state: I6 with copy "No transfers yet". Unseen indicator and `markAllSeen` semantics preserved.
- **Acceptance**: existing 200-entry JSON loads unchanged; delete and clear behave as today; list scrolls at 60 fps with 200 rows (lazy list).

### S8. Settings

See section 12. **Priority**: High.

### S9. About, Help, secondary screens

- **Priority**: Low. Keep `SharedInfoPage` content and callbacks; restyle with `LobbySection`/`LobbyGroupItem`, replace `FossCredit` cards with grouped rows, keep the loopback self-test and logs UI. No functional changes.

### S10. Loading, empty and error states

- Initial history/device load: show nothing for the first 250 ms, then `LobbyLoadingBlob` (C12) if still loading, to avoid flashes.
- Empty states use `LobbyEmptyState` (C12) with the matching illustration from section 4.3.
- Errors are inline `SettingsInfoCard`-style callouts with an action, never toasts for blocking problems.

## 10. Component-by-component implementation specification

All new code goes in `:shared/commonMain` unless stated. No new dependency is required (section 14).

**C1 `LobbyMotion` and `AnimationMode`** (Critical). New `design/LobbyMotion.kt`. Defines spatial and effects specs in fast/default/slow (starting values in 5.1) behind a `LocalLobbyMotion`. `AnimationMode { Full, Reduced, Off }` via `LocalAnimationMode`. `Off` returns `snap()`; `Reduced` keeps colour/alpha transitions only and disables scale, translation, infinite loops and shape morphs. Every optional animation in this document reads the mode. *Acceptance*: switching to Off makes no tween, spring or infinite transition run (verified with a Compose test and `mainClock`).

**C2 `LobbyTheme`** (Critical). Edit `LobbyExpressiveTheme` in `SharedUiComponents.kt`; new `design/LobbyColors.kt`. Add `ThemeMode { System, Light, Dark }` and `dynamic: Boolean`. `ObsidianDarkColors` stays as the Dark scheme unchanged. Author `ObsidianLightColors` in the same blue family: start from primary ≈ `#3F5FE0` on `#F6F7FB` surfaces with `onPrimary` white, `primaryContainer` ≈ `#DCE4FF`, tonal surface steps (Low → High) of about 3–4 % darkening, `outline` ≈ `#B5BCCB`. These are **proposals to tune**; verify WCAG AA for text pairs. System mode reads the OS setting via `isSystemInDarkTheme()`. Dynamic colour is Android-12+-only: provide `expect fun platformDynamicScheme(dark: Boolean): ColorScheme?` (Android actual calls `dynamicDarkColorScheme/dynamicLightColorScheme`; iOS and desktop return null). **Surface policy**: remove the default 1 dp outline border from `BouncyCard`; separate with tonal steps, keeping a `border` parameter for explicit use; selected state = container colour + corner morph, not a stronger border. Android actual also syncs status/navigation bar icon appearance to the resolved theme. *Acceptance*: Light/Dark/System render correct contrast; no hard-coded `Color(0xFF...)` remains in screens (the existing `Color(0xFFB3261E)` in `SharedInfoPage` moves to `colorScheme.error`).

**C3 `lobbyPressable` / `BouncyCard`** (Critical). Refactor `BouncyCard` press logic into `Modifier.lobbyPressable(shape, onClick, onLongClick)`: scale 0.96 with fast spatial spring, optional corner morph (press −7 dp, selected +4 dp, existing behaviour), ripple retained, fires `FeedbackManager.selection()`. Disabled when mode is Off. *Acceptance*: no tappable surface uses a bare `clickable` without feedback unless it is a text link.

**C4 `lobbyReveal(index)`** (High). First 9 items: alpha 0→1 and translationY 28 dp→0 with slow spatial spring, 45 ms stagger, once per item key (`rememberSaveable`); items beyond index 8 appear immediately; disabled in Reduced/Off.

**C5 `LobbySection`, `LobbyGroupItem`** (Critical). Corner scheme 20 dp outer / 4 dp inner, 2 dp gaps, whole section clipped to 28 dp; selected row morphs both ends to 20 dp and uses `secondaryContainer`. `surfaceContainer` rows on a `surface` page; `surfaceContainerHigh` for nested rows. Used by Settings, history, files, recent.

**C6 Settings components** (High). `SettingsRow` (leading tonal icon chip, title, optional description, trailing), `SettingsToggle` (whole row tappable, `Switch` with check/close thumb glyph from Phosphor, feedback on change), `SettingsSelectable` (radius 16→28 on select, replaces `SegmentedOptionCard`), `SettingsSlider` (title, value label, stepped slider with preview callback), `SettingsInfoCard`, `QuickToggleTile` (76 dp, radius 20→36 dp, icon bounce 0.6→1), `SettingsHubTile`, `SettingsCategoryPage` (tinted gradient hero, section list, footer tip). Accent per category comes from a fixed list of LoBBY-chosen tonal colours derived by a `tonal(accent)` helper.

**C7 `LobbySheet`, `SheetHeader`** (High). Wrap Material3 `ModalBottomSheet` (skip partial expansion, `surfaceContainerLow`, max width 640 dp) and provide `LocalSheetClose` so in-sheet buttons animate closed before calling `onDismiss`. Header: 44 dp tonal icon chip + title. Behaviour of `ModalBottomSheet` on iOS in CMP 1.7.3 is **\[UNVERIFIED\]**; fall back to an in-composition scrim + slide-up panel if gestures misbehave.

**C8 Buttons** (Medium). `LobbyPrimaryButton` (56 dp, icon + label, loading state shows the C12 blob), keep `ReactiveIconPill` and its −10° icon tilt for pill actions.

**C9 `DeviceAvatar` v2** (Critical). Extend existing `DeviceAvatar(name, trusted)` with `size`, `platform`, `state: AvatarState` (`Idle, Selected, Connecting, Waiting, Transferring(progress), Done, Error`). Visual grammar borrowed conceptually from Orion's install-state-on-icon: when connecting, the tile insets to \~88 % and its corners morph from 15 dp toward full round, a **wavy ring** (Canvas arc with sinusoidal radius, 2.5 dp amplitude) surrounds it, and a cut-out corner badge shows state (check, error). Platform badge bottom-start (16 dp), trusted badge bottom-end (existing). Content descriptions announce platform, trust and state.

**C10 `PondRadar`** (High). One `Canvas`: water disc (`primaryContainer` @ 10–18 % radial), rings per I1 spec, node layout slots. Nodes are composables positioned with `Layout`; rings and wash are drawn in the draw phase from a shared clock (section 11). Pauses when the app is not active (platform provides `LocalAppActive`).

**C11 `DropletLayer`** (High). Root-level overlay composable above navigation content; resolves source and target positions from an `AnchorRegistry` (`Modifier.anchor(key)` stores `boundsInRoot().center`) so it can fly between composables on the same screen or across a route change. Owns the `DropletController` state machine (A-08).

**C12 `LobbyEmptyState`, `LobbyLoadingBlob`** (Medium). Empty state: 96 dp illustration slot + title + body, 64 dp vertical padding. Loading blob: an authored 3-lobe blob whose radius at angle θ is `r(1 + 0.12 sin(3θ + t) + 0.06 sin(5θ − 1.3t))`, tinted `primary`; sizes 24–140 dp. This replaces Orion's library `LoadingIndicator` without a dependency.

**C13 `ThemeReveal`** (Low). Circular reveal from the tap point when the theme mode changes (A-14). Android actual captures a bitmap of the window; desktop and iOS use a 200 ms crossfade. Instant when mode is Reduced/Off.

**C14 `FeedbackManager`** (High). See section 12: one entry point `LocalFeedback.current.haptic(HapticEvent)` / `.sound(SoundEvent)`, backed by platform ports, honouring settings, debounce and previews.

**C15 Progress set** (Medium). Keep the four `ProgressBarStyle` bars and `WavyProgressBar` unchanged; add `WavyRingProgress` for avatars. All read progress inside `drawWithContent`/`graphicsLayer` lambdas so frequent updates do not recompose parents.

**C16 `FilePreviewStack`** (Medium). Up to three overlapping 56 dp tiles with MIME glyphs (document, image, video, audio, archive, generic from existing `mimeType`), +N badge. Real image thumbnails are a possible later enhancement and need platform decoders **\[UNVERIFIED\]**.

## 11. Animation-by-animation implementation specification

**Frame clock.** One `rememberLobbyClock()` returns seconds as a `State<Float>`, advanced with `withFrameNanos`, paused when `LocalAppActive` is false or mode ≠ Full. Ambient loops (I1 rings, I2 breathing, wavy phase) read it in the draw phase. One-shot sequences use `Animatable` inside controllers.

| ID | Name | Spec |
| --- | --- | --- |
| A-01 | Press squash | Scale 1→0.96 on press, release spring-back; fast spatial spring (≈ damping 0.6, stiffness 800). Cards add corner −7 dp. Off: none. |
| A-02 | Corner morph | `animateDpAsState` with fast spatial spring: press, selected +4 dp, group rows 4→20 dp when selected. |
| A-03 | Reveal stagger | As C4. |
| A-04 | Page transitions | Tab: fadeIn(default effects)+scaleIn 0.98 / fadeOut(fast). Push/pop: slideInHorizontally it/3 + fadeIn with default spatial spring. Reduced: crossfade 150 ms. Off: snap. |
| A-05 | Pond Radar | One ring every 1.8 s: radius 0→100 % of hero radius with FastOutSlowIn, alpha 0.35→0, stroke 2 dp. Stops when discovery stops (rings finish, no new). On a new device, ring tint pulses once to `tertiary` (400 ms). Reduced: static two rings. |
| A-06 | Device appear / disappear | Appear: scale 0→1 with fast spatial spring (slight overshoot), alpha 0→1 over 160 ms, one 400 ms ring at the node. Disappear (after 2 s grace): scale→0.6 + fade 200 ms. Layout reflow uses default spatial spring. |
| A-07 | Node select | Avatar corner 15 dp→full (fast spatial), label weight to Bold, other nodes alpha→0.6 (fast effects). |
| **A-08** | **Water-droplet send** | See below. |
| A-09 | Connection orbit | Status ring arc (sweep 90°) rotates 1 rev/1.4 s while Connecting/Pairing; during AwaitingAcceptance alpha breathes 0.5↔1.0 over 1.6 s in `tertiary`; during Sending becomes a determinate wavy ring. Reduced: static ring, colour change only. |
| A-10 | Incoming ripple | One ripple from the sender avatar every 2.4 s: radius 100→180 %, alpha 0.4→0, `tertiary`. Stops on decision. |
| A-11 | Completion | Ring sweeps to 360° (300 ms), avatar badge morphs to check with a 0.6→1 bounce, `SUCCESS` feedback. |
| A-12 | Fracture / failure | Three beads leave the avatar bottom with simple gravity (0→ +64 dp over 450 ms, staggered 60 ms), alpha→0; avatar shakes ±6 dp translationX ×3 in 300 ms; ring turns `error`. `ERROR` feedback. |
| A-13 | Proximity pull | Matching node translates toward hero centre with default spatial spring (350 ms), scale 1.15, ring pulse, `MEDIUM` feedback. |
| A-14 | Theme reveal | See C13; radius = progress × hypot(w,h) × 1.05 over slow effects spec. |
| A-15 | Quick tile bounce | Icon scale 0.6→1 on state flip; tile radius 20→36 dp. |
| A-16 | Progress styles | Unchanged (existing springs and wave phase). |
| A-17 | Sheet | Material sheet motion; in-sheet close buttons animate hide first. |
| A-18 | Loading blob | Continuous morph (C12), 1.4 s per cycle. |

### A-08 Signature water-droplet sequence (original design)

**Trigger.** The recipient is selected and files are ready. **The network call (`startTransfer`) starts at T0, simultaneously, and is never delayed by the animation.** Phase updates that arrive early are queued so the visuals cannot skip ahead of impact.

**Layers, bottom to top**: L0 water wash behind the target (radial `primaryContainer`, alpha 0→0.18); L1 three ripple rings; L2 droplet body (`primary`, with a soft crescent highlight at 35 % white, offset up-left); L3 trail (three dots, alpha 0.5/0.3/0.15 sampled at t−0.04/−0.08/−0.12); L4 the target `DeviceAvatar`; L5 status ring. Source S = anchor centre of the file tray (Send screen) or Send button (Home). Target T = anchor centre of the selected avatar.

**Timeline (Full mode)**

| Phase | Time from T0 | What happens |
| --- | --- | --- |
| P1 Form | 0–260 ms | Droplet grows at S, radius 0→14 dp on a spring (damping ≈ 0.55, stiffness ≈ 900; overshoots to ≈17 dp). A teardrop neck (cubic Bézier) links it to S, neck half-width 8 dp→0. `drop_form` sound (optional, very soft). |
| P2 Detach | 260–340 ms | Neck snaps. Squash-and-stretch along travel direction: scale-along 1→1.35, scale-across 1→0.8 over 80 ms linear. |
| P3 Travel | 340 ms → 340 + D | D = clamp(420 + 0.3·distanceDp, 480, 800) ms. Path: quadratic Bézier S→C→T, control C = midpoint lifted perpendicular by min(0.35·distance, 140 dp), at least 40 dp. Time warp t′ = 0.65t² + 0.35t (accelerates, falls into the target). Stretch eases 1.35→1.1 mid-flight, rising to 1.25 at the end. Radius 14→11 dp. Trail follows. |
| P4 Impact | at 340 + D | Droplet radius 11→0 dp in 140 ms (absorbed) while a flash circle at T grows to the avatar radius, alpha 0.5→0. Avatar squashes 1→0.88 in 70 ms then springs to 1 (damping ≈ 0.45, stiffness ≈ 500; overshoot ≈1.06); its corner morphs to full round (A-07). Nodes within 140 dp of T are pushed outward up to 6 dp and spring back (surface displacement). `MEDIUM` haptic + `drop_impact` sound on the first frame of impact. |
| P5 Ripples | impact + 0–900 ms | Three rings from avatar radius outward to +72 / +96 / +120 dp, delays 0/130/260 ms, 820 ms FastOutSlowIn, stroke 3 dp→0.75 dp, alpha 0.55→0. Each ring's radius is modulated by `1 + a(t)·sin(5θ + φ)`, a(t) = 0.035(1−t), φ seeded from `deviceId`, so rings wobble like a disturbed surface instead of perfect circles. |
| P6 Connect | from impact | Ring 1 does not fade: it becomes the status ring (A-09), driven by **real** `SendPhase`. |
| P7 Hand-off | when phase ≥ `Sending` and ≥ 1100 ms after impact | The avatar + ring hand off to the Transfer header (shared-element move, default spatial spring ≈ 450 ms); the transfer card content reveals with C4. If already on the Send page, the transfer card expands in place. |

Total visual time to the connection state ≈ 1.3–1.9 s depending on distance.

**Interruptions**

| Event | Behaviour |
| --- | --- |
| Cancel before impact | Reverse P3 with a 220 ms spring back to S, droplet absorbs (radius→0). `LIGHT` feedback. Transfer is cancelled via the existing operation. |
| Cancel after impact | Rings contract inward (300 ms), avatar returns to square-ish tile, status "Cancelled". |
| Receiver declines | Rings reverse inward (350 ms), avatar shake, Fracture beads (A-12), `ERROR` feedback, status "Declined". |
| Network failure / error | Same as decline with the real error text and a *Retry* button. If it happens mid-air, the droplet splits into three beads at its current position and falls. |
| Target goes offline before impact | Droplet drifts to the last known T and dissolves in 300 ms; message "X went offline". |
| Second tap / new recipient while active | Ignore taps on other nodes for the active window; the Cancel control retracts and a new selection restarts the sequence. |
| App backgrounded / rotation | Snap to the state-derived end pose on resume; nothing visual depends on elapsed time after impact except loops. The foreground service keeps transferring. |
| Reduced | No travel, no scale: a 200 ms tint crossfade on the avatar and one fading ring. |
| Off | Instant highlight and status ring. |

**Implementation notes.** A `DropletController` (commonMain state machine) owns `Animatable<Float>` values for each phase and emits `phase` and per-phase progress. One overlay `Canvas` draws L0–L3 and L5 in the draw phase; Paths are allocated once and `rewind()`ed per frame. **Do not use AGSL/`RuntimeShader`, blur-threshold metaballs or any Android-only API**; the neck is a plain cubic Bézier. Budget: ≤ 6 draw calls per frame beyond the avatar. If three consecutive frames exceed 24 ms, drop the trail and wobble for the rest of the sequence. Sounds and haptics fire from the controller, not from composables, so recomposition cannot double-trigger them.

**Acceptance.** (1) Using Compose test with `mainClock.autoAdvance = false`, assert P1→P7 order and the impact frame time within ± 1 frame of the formula; (2) impact always precedes the first `Connecting`-dependent ring change even when the network answers in < 100 ms; (3) every interruption row above ends in a stable state with no running animation; (4) Reduced and Off never translate or scale; (5) `startTransfer` is called within one frame of the tap.
