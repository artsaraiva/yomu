# Yomu — Paper-mâché Visual System

**Status:** Defined (issue [#19](https://github.com/artsaraiva/yomu/issues/19)). Implementation is a follow-up; this document is the spec that implementation maps to.

A reading-focused visual and interaction language for Yomu, inspired by Paper Mario and paper craft. This document is concrete enough to implement the core surfaces without inventing per-screen styles.

## Scope and boundary

The visual system governs two things and deliberately excludes a third:

- **Governs — [Chrome](../../CONTEXT.md):** the Compose-rendered Home, Settings (with its sub-screens), and Recent screens.
- **Governs — [Overlay controls](../../CONTEXT.md):** the floating button, reading panel and status toast drawn over live manga. The paper language applies, but legibility over arbitrary artwork is a hard constraint that outranks any cosmetic choice.
- **Excludes — [Typeset bubble](../../CONTEXT.md):** the translated text laid into a bubble over the page. Its appearance answers only to readability against the artwork underneath (today dark ink on a light fill). The paper aesthetic never touches it, and this redesign does not change translation correctness or bubble legibility.

Paper is expressed **procedurally** — through warm colour, shape, border, and offset shadow — never through photographic paper-texture image assets. See [ADR-0011](../adr/0011-procedural-paper-texture.md).

## Colour

Two modes: **day paper** (the primary identity) and **night paper**. Default follows the system setting; the existing `settings.theme` field selects an explicit mode. Warm cream paper carries the base, warm dark-brown ink carries text, and two saturated "sticker" accents carry action and information.

### Token roles and values

| role | use | day paper | night paper |
|---|---|---|---|
| `paper` | base screen surface | `#F4E9D0` | `#23201B` |
| `paper-raised` | cards, popups, sheets | `#FBF4E4` | `#2E2A23` |
| `ink` | primary text | `#2E2A24` | `#EDE3CE` |
| `ink-muted` | secondary text, captions | `#6B6353` | `#A99E86` |
| `accent` | the 読 mark and one primary action per screen | `#E4572E` | `#F0724A` |
| `on-accent` | text/icon on an accent fill | `#FFF8EC` | `#1C1915` |
| `secondary` | informational, low-frequency affordances | `#2A9D8F` | `#3FB8A8` |
| `edge` | borders, deckled lines, dividers | `#D8C7A5` | `#4A4235` |
| `success` | success state | `#3A7D44` | `#6FBF7B` |
| `error` | error state | `#C1352B` | `#F0776C` |
| `warn` | warning state | `#C67A00` | `#E7A83A` |

Two accents only. More fights the calm reading focus. The hero accent is a warm Paper-Mario vermillion; the secondary is a muted teal for informational, less-frequent affordances.

### Material3 ColorScheme mapping

| Material3 slot | token |
|---|---|
| `background` / `surface` | `paper` |
| `surfaceVariant` / `surfaceContainer*` | `paper-raised` |
| `onBackground` / `onSurface` | `ink` |
| `onSurfaceVariant` | `ink-muted` |
| `primary` | `accent` |
| `onPrimary` | `on-accent` |
| `secondary` / `tertiary` | `secondary` |
| `outline` / `outlineVariant` | `edge` |
| `error` | `error` |

### Contrast — WCAG AA

The bar is **AA**: **4.5:1** for body text, **3:1** for large text (≥18.66px bold / ≥24px), UI components, and any border that carries meaning.

- Body text is always `ink` on `paper`/`paper-raised`. `accent` is for large text, icons, and fills only — **never body-size text on paper**, where it does not reach 4.5:1.
- Implementation carries a computed contrast table for every foreground/background token pair, per mode. Any hex nudge to pass AA comes from that table, not from eyeballing.

## Typography

Legibility where text is dense; personality where it is cheap.

- **Body / UI / label:** the system font (Roboto). Honours the user's font-scale setting; never overridden with a fixed size that ignores it.
- **Display (titles + Home hero only):** one bundled **OFL-licensed** rounded, hand-lettered display face. It carries most of the paper personality across a handful of large headers. The implementation names the exact font and its license; if no suitable OFL face is found, it falls back to a bold-weight styled system face. The [typeset bubble](../../CONTEXT.md) never uses the display face.

### Type scale

| token | role | face |
|---|---|---|
| `display` | Home hero | display |
| `title` | screen + section titles | display |
| `body` | primary content | system |
| `label` | buttons, controls | system |
| `caption` | secondary / metadata | system |

## Surface and shape

Paper made concrete, procedurally (per [ADR-0011](../adr/0011-procedural-paper-texture.md)). Restrained stacked paper — not literal cutout collage.

- **Corners:** generous rounded radius on paper surfaces.
- **Border:** a thin `edge` (warm ink) stroke defines each surface on a screen. A popup has none: its scrim and shadow set it apart.
- **Layering:** a hard offset shadow, with no blur, sells stacked paper. **Elevation encodes interactivity** (see states).
- **No tilt on chrome cards** — rotation fights scannability and text baselines. Any playful rotation is reserved for decorative, non-content elements.
- **Deckled / torn edge** is an accent used sparingly, not on every surface.

### Elevation levels

**A shadow always darkens what it falls on, in both modes.** The shadow is what shows a surface can be pressed. A shadow that lightened would read as a highlight edge, not as height. So the colour follows the palette: `ink` at 12% where `ink` is darker than `paper`, and a dark tone where it is lighter.

| mode | shadow colour | why |
|---|---|---|
| day paper | `ink` at 12% | dark ink darkens light paper |
| night paper | `#0C0A07`, a warm near-black, at 40% | night `ink` is cream and would lighten. At 40% the shadow darkens `paper` and `paper-raised` by a step you can see but stays brown, not a black slab. Over a white manga page, an overlay control's 1 dp shadow still shows plainly |

`PaperShadowTest` holds the rule for every palette, in CIELAB lightness (L*), where equal steps look about equally far apart:

- A card's shadow darkens `paper` and `paper-raised` by at least 3 L*. That is just past the smallest difference visible between two patches side by side, and a card's shadow is 3 dp deep.
- An overlay control's shadow darkens a white page, and the panel's `paper-raised` under its buttons, by at least 5 L*. That is about twice the card's step, because the strip is only 1 dp deep and a thin mark needs more difference to show.
- No shadow darkens a white page by more than 40 L*. The page then stays on the light side of mid-grey, so the shadow reads as a shade of it, not a dark band. One colour serves every background, so this also caps how dark the shadow gets on night paper.

A popup's shadow falls on its scrim, not on paper, and the scrim is darker than any paper, so the shadow shows less there. On a night sheet's scrim (`#181612`) it is only about 2 L* darker; by day it is about 5. A popup stands apart mainly by its raised paper against the scrim, and its shadow adds little, by night most of all. For the warm tone to clear 3 L* on the night scrim it would need about 63% alpha, which darkens white by about 57 L*.

Every shadow is drawn the same way: the surface's own shape in the palette's shadow colour, moved right by half the level's offset and down by all of it, with no blur. Yomu's screens and overlay controls use no Material or Android elevation, which would blur it.

| level | offset (right, down) | surfaces |
|---|---|---|
| `page` | none | the base `paper` background, a screen's header, and any paper button while pressed or disabled. The floating button's ring is an overlay control, not a paper button, and keeps its shadow while pressed |
| `card` | 1.5 dp, 3 dp | content cards (`PaperSurface`) and paper buttons on the app's screens (`PaperAction`, `PaperButton`) |
| `popup` | 2.5 dp, 5 dp | sheets (`PaperSheet`) and dialogs (`PaperDialog`) |
| `overlay-control` | 0.5 dp, 1 dp | everything drawn over the manga: the floating button's ring, the progress capsule, the status line, the box layer's instruction, the bubble card, the reading panel, the kept box's "×", and the paper buttons on any of them. Minimal: legibility first |

The levels are `PaperElevation` in `ui/theme/PaperShadow.kt`. Compose surfaces draw theirs with `Modifier.paperShadow`. The overlay's Views keep the shadow inside the view, so a window never needs room around its control. The panel, bubble card, status line and box instruction take `overlayControlPaper`, and their buttons take `paperButtonBackground`, both from `ui/theme/OverlayPaper.kt`. The ring (`FloatingButtonView`), the capsule (`ProgressCapsuleView`) and the kept box's "×" (`KeptBoxRemoveHandle`) draw their own shape, so they draw its shadow too, from `overlayShadow()` and `colors.shadow`. A bottom sheet stands on the screen's bottom edge, so none of its shadow shows below it (`grounded`). On a phone the rest falls past the screen's right edge; it shows down the sheet's side only where the sheet is narrower than the screen, as in landscape.

A screen's header is part of the `page` level: Back, the title and the screen's one action, drawn straight on `paper` with no surface, shadow or line of its own. It stays at the top while the screen scrolls under it, and its title shrinks from `headlineLarge` to `titleLarge` and moves up once the screen leaves the top, while the header keeps the height it had at rest, two-line titles included. On a short screen, such as a phone in landscape, or one the keyboard leaves under 480 dp (measured inside the system bars and the keyboard), the header is a single 48 dp row instead, at rest and scrolled: Back, the title at `titleLarge` and the action, so the body gets the height. In both cases the header's height follows the screen's and never the scroll, since a header that shrank on scroll would let a body that only just overflows fit, scroll back to the top and grow the header again. The header grows with the font size rather than clipping. It is `PaperScreen` in `ui/theme/PaperScreen.kt`, which Settings, its sub-screens and Recent use.

### Popups

Sheets and dialogs are one kind of paper: `paper-raised` with 28 dp corners (the top two on a sheet), at the `popup` level, with no outline, a `titleLarge` title in `ink` and body text in `ink`.

- **Buttons.** A dialog's confirming action is a `PaperButton`; each other action is a `PaperTextButton`, its label in `ink`, never the accent. A dialog hands its actions to `PaperDialog` as `DialogAction`s and never draws a button itself. A sheet uses the same two buttons.
- **Sheet rows.** A row that picks one of a set is a `PaperSheetRow`: a check beside the chosen row, and the same room kept on the others so the titles line up. A row that leaves the app, such as a web page, is a `PaperLinkRow`: no room for a check, and an external-link icon at its end that a screen reader hears with the row as "Opens outside Yomu".

## Component states

Every interactive surface defines all five. States reuse colour tokens above — no new colours.

- **Loading:** paper skeleton blocks in muted `paper-raised` with a gentle shimmer, or a small paper-craft spinner for indeterminate waits.
- **Error:** an `error`-edged surface, a plain-language message, and exactly one retry action. Never a raw stack trace or code.
- **Empty:** a light paper motif plus a single primary action — never a dead end.
- **Success:** a brief `accent` confirmation (toast / checkmark) that self-dismisses.
- **Disabled:** desaturated paper, **shadow removed so the surface lies flat**, `ink-muted` label, non-interactive.

**Rule:** elevation encodes interactivity. Disabled surfaces drop their shadow and lie flat; pressed surfaces sink, losing their shadow while held.

## Controls

Each kind of selection control has one look, on the app's screens and in the reading panel alike. A chosen state is drawn in `ink`, never in `accent`: the accent belongs to the 読 mark and at most one primary action per screen, so a screen of switches and radios does not compete with it.

The colours are defined once, as `YomuColors.controls` in `ui/theme/PaperControls.kt`, and both the Compose components and the panel's Views read them:

| role | token | used for |
|---|---|---|
| `on` | `ink` | an on switch's track, the picked segment, a radio's dot and ring, a slider's thumb and travelled track |
| `onMark` | `paper-raised` | what sits on `on`: an on switch's thumb, the picked segment's label |
| `off` | `ink-muted` | an off switch's outline and thumb, an unpicked radio's ring, the bar's outline, the track ahead of a slider's thumb |
| `surface` | `paper-raised` | the paper under an off or unpicked state |
| `divider` | `edge` | the line between two segments |
| `disabled` | `ink-muted` at 38% | a control that can't be used now |

| control | treatment | app screens | reading panel |
|---|---|---|---|
| **Switch** | A 52×32 dp pill. Off: `surface` track with a 2 dp `off` outline and a 16 dp `off` thumb at the start. On: track filled with `on` and a 24 dp `onMark` thumb at the end. The state shows in fill, side and size, not in colour alone. | `PaperSwitch`, inside a row that is the switch | a framework `Switch` dressed by `styleAsPanelSwitch` |
| **Segmented choice** | One bar with a 1 dp `off` outline and 12 dp corners, `divider` lines between segments, the picked segment filled with `on` and labelled in `onMark`. Used for two to four short, always-visible options. | `PaperSegments` | `PanelSegments` |
| **Radio** | Material's radio in the control colours: `on` ring and dot when picked, `off` ring when not. Used for a list of choices, one per row; the row is the tap target. | `PaperRadio` | a framework `RadioButton` tinted by `applyPaperColors` |
| **Slider** | `on` thumb and travelled track, `off` track ahead of it. Steps draw no ticks, which would turn a long slider's track into a dotted line. The thumb is a flat disc with no shadow, and a faint `on` halo shows while it is held. | `PaperSlider` | none |
| **Section label** | The label over a group of rows: sentence case, the `label` type style in `ink-muted`, announced as a heading. Never uppercase. | `SectionLabel` | none |

One drawable, `PaperSwitchDrawable`, paints the switch in both places, and the shared measurements live in `PaperSwitchSpec` and `PaperSegmentsSpec`, so a change to a control is one edit.

Rules that hold for every control:

- **Contrast.** On against off, and each mark against what it sits on, is at least 3:1 in both modes (WCAG 1.4.11). An on switch's `ink` track against the off track's `paper-raised` is 13.0:1 in day paper and 11.2:1 in night paper; the off outline and thumb against `paper-raised` are 5.4:1 in both. `PaperControlsTest` holds these.
- **Touch target.** The tappable area is at least 48 dp a side, whatever the size of the drawing.
- **Screen readers.** A control keeps its platform role (switch, radio button) and its state announcement; the paper look is paint only.

## Motion

Cheap, short, paper-physical.

- **Appearance:** a short settle with slight overshoot — paper dropping into place. ~150–250ms.
- **Popups:** scale + fade from their origin point.
- **Screen transitions:** a quick horizontal slide. A paper "fold" is reserved for the Home hero only.
- **`reduce-motion` is a hard requirement, not a nicety:** overshoot and fold collapse to a plain fade.
- **No continuous or looping animation anywhere in chrome** (battery + distraction). Overlay controls animate minimally — they sit over live artwork.

## Navigation

The real reading happens in the overlay, not the chrome, so the chrome is shallow management UI that gets out of the way.

- **No navigation bar.** **Home** is the root and the app's one hub; **Settings** (with its sub-screens) and **Recent** open from it and return with Back; a settings page can open further screens of its own (a translator's setup, say). The graph is `ui/navigation/AppNavigation.kt`.
- **Home is dominated by one large "start" affordance** that gets the user into capture fast. It is the screen's one primary action, so it alone takes the hero `accent`; there is no active-tab state to colour.
- **Settings and Recent share one pinned header, `PaperScreen`** (`ui/theme/PaperScreen.kt`): Back, the title and an optional action stay in reach while the body scrolls under them. The header has no surface of its own and takes no accent.
- Screen transitions are the quick horizontal slide in § Motion; with `reduce-motion` they are a fade.
- Immersion / edge-to-edge behaviour of the *overlay itself* is out of scope here — it is not chrome.

## Supported screen sizes

- **Phone portrait is the design target** — a reading app used one-handed.
- On wider or foldable screens, chrome centers in a **capped-width content column** with paper margins rather than stretching line lengths.
- **Landscape is supported functionally** (usable, scrollable) but not separately art-directed.
- **Overlay controls keep safe-area / edge clearance** so they never land off-screen or under system bars.

## Accessibility summary

- Colour contrast meets **WCAG AA** (§ Colour), verified by a computed table per mode.
- Text honours the user's **font-scale** setting.
- **`reduce-motion`** collapses expressive motion to fades.
- State is never signalled by colour alone — error/success/disabled also carry shape, icon, or elevation cues.

## Acceptance mapping (issue #19)

- *A small visual system covers the core app surfaces and overlay controls* → § Scope, Colour, Typography, Surface, Navigation.
- *States for loading, error, empty, success, and disabled are defined* → § Component states.
- *Accessibility basics and supported screen-size behavior are explicit* → § Accessibility, § Supported screen sizes.
- *Concrete enough to implement without inventing per-screen styles* → tokens, type scale, elevation levels, and named states are all pinned to values.
