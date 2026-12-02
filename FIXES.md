Build Status

Current build: SUCCESSFUL.

Proceed with the following improvements and additions. Do not introduce regressions or unnecessarily modify existing working architecture.

1. Phase 6 Scaffolding

- Add the scaffolding required for Phase 6.
- Follow the existing project architecture and conventions.
- Only introduce the necessary structures, interfaces, placeholders, and integration points.
- Do not prematurely implement Phase 6 functionality.

2. Navigation and Back Gesture

- Fix Android navigation gesture mapping.
- Currently, the system back gesture closes the application directly.
- It should navigate to the previous screen/menu wherever possible.
- When the user is already on the home screen, pressing back should display an exit confirmation dialog.
- Close the application only after explicit confirmation.

3. Settings Improvements

The main Settings screen is already well-designed. However, its nested subpages need substantial UI improvements.

General requirements:

- Remove unnecessary horizontal margins. Settings subpages should use the available screen width.
- Remove the redundant top section containing the old back button and page tag/name.
- Maintain consistent visual language across all settings screens.
- Persist settings across application restarts and application updates.
- Preserve existing settings values when migrating storage or changing persistence mechanisms.
- Persist scroll positions when navigating between tabs and views. Returning to a previously visited screen should restore its previous scroll position.

Transfer Performance:

- Navigate to Settings → Transfer Performance → Benchmark Throughput.
- Restructure and redesign the benchmark throughput section.
- Use the Sound & Haptics page as the visual and structural reference.
- Improve information hierarchy, spacing, controls, and overall presentation.

Storage and WebDAV:

- Restructure and redesign the Storage and WebDAV settings interfaces.
- Bring them in line with the quality and consistency of the Sound & Haptics page.
- Improve layout, grouping, spacing, and interaction patterns.

4. Home Page Redesign

Redesign and revamp the home page.

Pay particular attention to:

- The overall layout and visual hierarchy.
- The Turn On and Send Files buttons.
- Button proportions, spacing, visual feedback, and interaction states.
- Consistency with the redesigned settings interface.

Add appropriate haptic feedback and click sounds to interactive elements.

Do not introduce unnecessary features or change existing functionality.

5. App-Wide Haptics and Sound Feedback

Implement haptic feedback consistently throughout the application.

Requirements:

- Provide appropriate feedback for button presses, toggles, selections, navigation, and important actions.
- Use different feedback intensities where appropriate.
- Avoid excessive or repetitive vibration.
- Add click sounds to relevant interactive elements.
- Respect system settings and the application's Sound & Haptics preferences.
- Centralize haptic and sound handling rather than implementing independent mechanisms throughout individual screens.
- Ensure feedback does not interfere with UI responsiveness or animations.

6. Full-Width Application Layout (Separate Commit)

IMPORTANT: Implement this as a completely separate Git commit.

- Remove the unwanted horizontal margins affecting the overall application layout.
- Make the entire application use the available screen width.
- Ensure consistency across the home page, settings, nested settings pages, and other relevant views.
- Preserve appropriate internal padding for individual components.
- Do not confuse full-width layout with removing component-level spacing.

This change must remain independently reversible without affecting the other improvements.

Implementation Guidelines

1. Inspect the existing implementation before modifying anything.
2. Reuse existing components, architecture, and utilities wherever possible.
3. Avoid duplicating functionality, especially persistence, navigation, haptics, and sound handling.
4. Preserve backward compatibility with existing settings and stored data.
5. Do not break existing transfer functionality or the established cross-platform architecture.
6. Avoid unnecessary dependencies.
7. Maintain the existing typography and iconography. Do not replace them as part of these redesigns.
8. Test navigation, persistence, scroll restoration, and haptic feedback.
9. Keep changes logically separated into commits.

Expected Git Commit Separation

1. "feat: add phase 6 scaffolding"
2. "fix: correct back navigation and exit confirmation"
3. "feat: improve settings subpages and persistence"
4. "feat: redesign home screen and add interaction feedback"
5. "feat: implement app-wide haptics and sound feedback"
6. "style: migrate application to full-width layout"

The full-width commit must remain independent and reversible.

Final Requirement

Prioritize implementation quality over the number of changes. Preserve existing working functionality, avoid unnecessary refactoring, and ensure the application builds successfully after each logical stage.
dont bump to beta yeyt
