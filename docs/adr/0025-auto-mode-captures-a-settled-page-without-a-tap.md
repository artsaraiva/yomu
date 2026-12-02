# Auto mode captures a settled page without a tap

**Status:** accepted, 2026-12-02. Decides [#573](https://github.com/artsaraiva/yomu/issues/573), which grew out of the request in [#427](https://github.com/artsaraiva/yomu/issues/427).

Until now Yomu captured the screen only when the reader tapped the floating button, and the README promised exactly that. While the reader switches auto mode on, Yomu also captures the page the screen settles on and translates it with no tap. It is off until the reader switches it on, from the reading panel or Settings, and it stays on until they switch it off or a page fails. The README now reads "only when you tap it, or while auto mode is on; frames never leave the phone". With the reader's own server as translator, each page auto mode translates sends its text there, as a tapped page does, and the switch says so.

## How a page is chosen

- **Settled means no new frame for 500 ms.** The screen mirror Yomu already holds for the overlay session delivers a frame only when something on screen changes. Yomu takes and drops each one without decoding it, so a still screen costs nothing while nothing on it keeps drawing. Android's screen-sharing timer in the status bar does, a frame each second on the emulator, and only reading a frame tells a tick from a new page. So a settled check reads the newest frame where it lies, without copying it, and the frame is copied only for a new page. On the emulator a check took 4–10 ms, mostly Android mapping the frame for reading; copying and fingerprinting the whole frame took 23–34 ms and allocated about 44 MB. A reader app that hides the status bar draws no such frames.
- **New means at least a quarter of the fingerprint changed** since the last page started, by a tap or by auto mode. Each cell's mean comes from about 8 × 8 of its pixels spread across it, for a check and for page recall alike. Page recall's own test, every cell within 4/255, would count a toolbar or a fading page counter as a new page. Over real pages framed on a 1080 × 2400 screen, a page turn changed 59–62% of the cells, a gallery's toolbars 19%, a page counter at most 1% and a 40-pixel scroll 43–55%. Google Photos in its light theme also turns the white around a page black when it hides its toolbars, which changes far more than a quarter, so that page is translated again; with page recall on, a later toggle shows the remembered page at once.
- **Only a bare screen.** Nothing of Yomu's but the floating button and the status line may be drawn, and no Yomu screen may be in front, so a settled frame never shows Yomu's own drawing. Turning the page is unchanged: the first swipe or tap clears a drawn page and the next one turns it.
- **A cancelled page stays skipped**, since it counts as started.

## Considered Options

- **Poll the screen every so often and fingerprint each frame.** Rejected: it works while nothing changes.
- **A second, small screen mirror for the checks**, cheap to read whole. Not possible: since Android 14 a screen-sharing session gives one mirror.
- **Run only while a chosen reader app is in front**, through usage access or an accessibility service. Rejected for now: either is a special permission readers distrust. Auto mode reacts to any screen that settles, and a screen with no bubbles draws nothing.
- **Let touches pass through the drawn page**, with one window per bubble, so one swipe turns the page. Left for its own issue if the two-gesture flow feels clumsy in use.
- **A rule of its own for long strips.** Left for its own issue if a real strip misbehaves; each view that settles is translated, as a zoomed page is.
