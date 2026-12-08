# Accessibility

Target: WCAG 2.2 AA where it applies to a native app (Section 26). The audit had two
halves; only the first can be *proven* without a device.

## 1. Colour — verified by test

`PaletteContrastTest` computes WCAG contrast for every text/background pair the UI
draws, in both themes (text ≥ 4.5:1, outlines ≥ 3:1), from the same constants the
theme is built from, so a palette edit that breaks contrast fails a test.

**What the audit found:** the theme overrode only 7 of Material's ~30 colour roles and
let Material's baseline defaults fill in the rest — including `onPrimary`, `onSecondary`
and every container. Those defaults aren't visible here and change between Material
versions, and one pairing was provably bad: white on the brand teal is **2.49 : 1**.
Now every text-bearing role is explicit and checked; the light secondary is a deeper teal
of the same hue (the brand teal remains the launcher-icon accent, where it carries no text).

Not covered: Android 12+ *dynamic colour* (wallpaper-derived, with the platform's own
contrast guarantees), and the non-text backdrops left to Material's defaults
(`surfaceContainer*`, `outlineVariant`, scrim).

## 2. Semantics — fixed by reading, **not yet tested**

| Defect | Fix |
|---|---|
| Every `ActionButton` was announced twice ("Like, Like") — the icon's description repeated the visible label | Icon is decorative; the label is the one announcement |
| No button role; liked/saved state shown **by colour alone** (WCAG 1.4.1) | `Role.Button`, and an announced `selected` state (the icon also changes shape) |
| `VideoCard` read the title twice (thumbnail description + title) and the creator twice (avatar + name); duration read as a bare "12:03" | Thumbnail/avatar decorative; duration spoken ("12 minutes, 3 seconds"); progress bar labelled |
| No custom `clickable` said what it does | `onClickLabel`: "Watch", "Open channel", "Open player", "Show more/less" |
| Description expander gave no state | `stateDescription` Expanded/Collapsed |
| **No headings anywhere**, so no heading navigation | Headings on Settings sections, Comments, Related videos, History date groups |
| Mini-player row had a fixed 56 dp height — clips at large font scale | `heightIn(min = 56.dp)` |
| Video player view had no name | "Video player" |
| Sign-in failure appeared silently | `liveRegion = Polite` |

Already right: all remaining `contentDescription = null` are genuinely decorative (icons
beside their text); every `IconButton` has a description and a 48 dp target; the theme
chooser and switches are real radio/switch semantics with whole-row targets; all
typography is in `sp`.

## 3. What only a person with a device can verify (not done)

- [ ] **TalkBack walkthrough of each screen** — focus order, that cards read sensibly, that
      the player's own controls are reachable and labelled (they come from Media3)
- [ ] **Font scale 200 %** and **display size** at maximum on a small phone
- [ ] **Switch Access / keyboard** navigation and visible focus
- [ ] **Colour-blind and greyscale** check of selected/unselected states
- [ ] **Remove animations** setting honoured
- [ ] Landscape and PiP: controls remain operable

## Known gaps

* **No captions UI.** Captions can be *present* in a playback source, but there is no
  picker or toggle — for deaf and hard-of-hearing users that is the most significant
  gap here, and it is a feature gap rather than a tweak.
* No custom accessibility actions on cards (e.g. "Save to Watch later" reachable without
  finding the overflow menu).
* Playlists and Downloads rows haven't had the per-row semantics review the cards had.

## Fullscreen button (Phase 7D)

The fullscreen button is an `IconButton` with a state-dependent `contentDescription` ("Enter full screen" / "Exit full screen"), drawn white on a 45 % black circle over the video and shown with the playback controls. Its touch target is the standard 48 dp `IconButton`. Not yet verified with TalkBack on a device.
