# LIFELOG Android UI Redesign

## Direction

The Android experience is moving to a calm, editorial personal-space interface rather than a dense control-panel aesthetic. The redesign preserves the existing Kotlin Multiplatform/Compose architecture, repositories, vault behavior, encryption, and feature data model.

## Visual foundations

- **Surface palette:** warm near-white surfaces in light mode; deep green-black surfaces in dark mode.
- **Accent:** user-selectable Forest, Ocean, Violet, or Sunset accent remains the single primary color identity.
- **Shape language:** large 22–30 dp rounded cards for major surfaces; 12–18 dp for controls and icon wells.
- **Typography:** a shared editorial type scale gives page titles, section titles, body copy and labels consistent weight, line-height and spacing.
- **Hierarchy:** clear page title, short supporting copy, one primary action, then grouped content.
- **Motion:** existing motion preference controls animation; transitions remain restrained and non-essential.
- **Privacy cues:** local storage and encryption status are presented as concise status text, not repeated warning banners.

## Adaptive behavior

- Compact phone widths use a five-destination bottom navigation and two-column dashboard/workspace grids.
- Medium and expanded widths use the existing navigation rail and wider three-column dashboard grid.
- Journal metrics wrap to two columns on compact layouts rather than squeezing three cards into a narrow row.
- Settings and workspace content remain scrollable and preserve all existing actions.

## Implemented in this phase

- Updated shared hero, section-heading, workspace-tile, empty-state and metric-card components.
- Updated app surface colors and shared header styling.
- Reworked compact bottom navigation into Home, Journal, Goals, Mood and More destinations.
- Reserved a weighted, full-width content viewport above the compact bottom navigation so dashboard, journal, workspace and settings lists cannot push the navigation bar below the visible phone screen.
- Removed a duplicate Home destination from the compact navigation row; retained one Home, Journal, Goals, Mood and More destination.
- Android is the active delivery target; desktop/other operating-system UI work is deferred until Android completion.
- Android activity requests `adjustResize` for the software keyboard; diary and workspace editor dialogs apply IME insets and remain vertically scrollable on short screens.
- Responsive dashboard hero actions stack vertically below 380 dp; above that width they remain side-by-side.
- Device QA matrix still required: compact phone portrait/landscape, 600–839 dp tablet/foldable, 840 dp+ expanded window, keyboard-open editor, and enlarged system font.
- Reworked dashboard hierarchy, overview metrics, workspace grid and recent-entry cards.
- Added a settings landing heading and refined settings toggle/information cards.
- Made journal metrics responsive on compact widths and converted attachment actions to a horizontally scrollable action strip.
- Rebuilt the journal editor as a scrollable, adaptive writing surface with a clear title/body hierarchy, word and character counts, tag input, mood chips and explicit local-storage cue.
- Rebuilt the vault setup/unlock gate as a centered, width-constrained privacy card with encrypted/local status, scroll-safe controls and preserved passphrase, biometric and recovery-key flows.

## Next redesign phases

1. Redesign workspace-specific layouts (Mood, Goals, Memories, Dreams, Travel, Timeline, Insights and Legacy) with feature-appropriate summaries and empty states.
2. Rework backup, restore, recovery-key and attachment-preview dialogs with clearer recovery guidance and consistent adaptive surfaces.
3. Add an accessibility pass: semantic labels, focus order, contrast, scalable typography and large-font layouts.
4. Add Compose UI tests and screenshot-based regression coverage for compact, medium, expanded, light and dark modes.

## Non-goals

This is a presentation redesign. It does not change encryption formats, database schemas, backup semantics, sync protocols, or data retention behavior.


## Visual polish expansion — December 2026

- Expanded accent identity from four to nine palettes: Forest, Ocean, Violet, Sunset, Emerald, Rose, Amber, Cyan and Indigo. Palette colors propagate to primary, container, secondary/tertiary surfaces in light and dark schemes.
- Added a gradient LIFELOG monogram mark to the in-app header with a restrained elevation treatment.
- Added glossy gradient icon wells to workspace tiles and soft accent-tinted metric surfaces.
- Existing spring press feedback, animated content-size transitions and navigation selection motion remain controlled by the Motion & transitions setting. Motion is decorative and does not carry essential information.
- The Android adaptive navigation and existing light/dark appearance control are preserved.

- Updated the Android adaptive launcher foreground and legacy vector logo with a multicolor open-book mark; the launcher background now uses a deep blended gradient.
