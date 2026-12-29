#!/usr/bin/env python3
"""Translates one page through the overlay on a phone or emulator and pulls its page report (#379).

Usage:
  scripts/page-report.py [--after-page] [--region L,T,R,B]... <page> <out-dir>
  scripts/page-report.py --compare <report-dir> <report-dir>

<page> is a .jpg path, or the file name of a page already on the device; a path that is not on the
device yet is pushed to /sdcard/Pictures. The page opens in Google Photos as Photos last showed it,
so show or hide its toolbar first to match what you are testing. Reading must be on, sharing the
entire screen.

--region translates only that box of the screen, in capture pixels, as a region (#575): the script
opens the reading panel, taps "Translate part of the screen" and drags the box. Capture pixels are
screen pixels unless the capture is scaled. Start the box clear of the left and right edges, unless
it starts in the middle 200 dp of the screen's height, which the box layer keeps (#581): elsewhere a
drag that starts in the system's back-gesture strip goes to the system, not to the box. A box stays
for later pages until it is let go (#582), so the script lets each one go from the reading panel
before the next box, and the last once the report is pulled. Repeat --region to draw several boxes
in turn, each once the one before has finished; a box drawn on the screen of the last page joins it
(#579). --after-page first translates the whole page and dismisses it, so the boxes join
the page; the report is pulled after the last box.

<out-dir> gets the unzipped report (capture.png, page.json, reply.txt) and done.png, a screenshot of
the drawn page. --compare pairs the bubbles of two pulled reports by position, since bubble ids
shift between runs. With more than one device attached, set ANDROID_SERIAL.
"""
from __future__ import annotations

import io
import json
import re
import statistics
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path
from typing import Callable

APP = "com.yomu.app"
PHOTOS = "com.google.android.apps.photos"
REPORT_BUTTON = "Report page"
REGION_BUTTON = "Translate part of the screen"
LET_GO_BUTTON = "Stop translating part of the screen"
BOX_TITLE = "Drag a box over the text"
LEGACY_BOX_HINT = BOX_TITLE + " \u00b7 Start away from the edge \u00b7 Tap to cancel"
# Any error the service logs ends the page without a report; the two successes are a run and a recall.
PAGE_ENDED = re.compile(r"Pipeline complete|Page recall hit=true| E OverlayService")
PAGE_TIMEOUT_S = 300


def adb(*args: str) -> str:
    return subprocess.run(["adb", *args], check=True, capture_output=True, text=True).stdout


def adb_bytes(*args: str) -> bytes:
    return subprocess.run(["adb", *args], check=True, capture_output=True).stdout


def fail(message: str) -> None:
    sys.exit(f"page-report: {message}")


def media_id(name: str) -> str | None:
    rows = adb("shell", "content query --uri content://media/external/images/media --projection _id:_display_name")
    ids = re.findall(rf"_id=(\d+), _display_name={re.escape(name)}\s*$", rows, re.M)
    return ids[-1] if ids else None


def page_on_device(page: str) -> str:
    name = Path(page).name
    found = media_id(name)
    if found:
        return found
    if not Path(page).is_file():
        fail(f"{name} is not on the device and {page} is not a local file")
    adb("push", page, f"/sdcard/Pictures/{name}")
    # An unscanned file makes Photos open a different image.
    adb("shell", f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/{name}")
    time.sleep(2)
    return media_id(name) or fail(f"MediaStore never listed {name}")


def yomu_windows() -> list[str]:
    windows = adb("shell", "dumpsys window windows").split("\n  Window #")
    return [w for w in windows if re.match(r"\d+ Window\{\w+ u0 com\.yomu\.app\}", w)]


def floating_button() -> tuple[int, int]:
    """Centre of the floating button: the only square Yomu overlay window."""
    for window in yomu_windows():
        size = re.search(r"\((\d+)x(\d+)\)", window)
        frame = re.search(r" frame=\[(\d+),(\d+)\]\[(\d+),(\d+)\]", window)
        if size and frame and size[1] == size[2]:
            left, top, right, bottom = map(int, frame.groups())
            return (left + right) // 2, (top + bottom) // 2
    fail("no floating button: turn reading on in Yomu first")


def page_drawn() -> bool:
    """The drawn page is the one full-screen Yomu window with a transparent surface."""
    return any("(fillxfill)" in w and "fmt=TRANSPARENT" in w for w in yomu_windows())


def _window_dump() -> str:
    """Include overlay windows that a plain uiautomator dump skips."""
    adb("shell", "uiautomator dump --windows /sdcard/page-report-ui.xml")
    return adb("shell", "cat /sdcard/page-report-ui.xml")


def _box_layer_visible() -> bool:
    """The current overlay separates its title from the instructions. Older builds used one description."""
    for node in ET.fromstring(_window_dump()).iter("node"):
        if node.get("package") == APP and (node.get("text") == BOX_TITLE or node.get("content-desc") == LEGACY_BOX_HINT):
            return True
    return False


def node_centre(attribute: str, value: str) -> tuple[int, int] | None:
    """Centre of a node in any window."""
    ui = _window_dump()
    found = re.search(rf'{attribute}="{re.escape(value)}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', ui)
    if not found:
        return None
    left, top, right, bottom = map(int, found.groups())
    return (left + right) // 2, (top + bottom) // 2


def clear_overlay(button: tuple[int, int]) -> None:
    """Closes the reading panel and dismisses a drawn page, either of which eats the next tap."""
    for _ in range(3):
        close = node_centre("content-desc", "Close reading panel")
        if close:
            adb("shell", f"input tap {close[0]} {close[1]}")
        elif page_drawn():
            # A tap immediately starts a new translation. Hold to dismiss, then close the panel above.
            adb("shell", f"input swipe {button[0]} {button[1]} {button[0]} {button[1]} 1500")
        else:
            return
        time.sleep(1)
    fail("the reading panel or a drawn page would not go away")


def reports() -> list[str]:
    # The folder appears with the app's first report; until then, there are none.
    return adb("shell", f"run-as {APP} sh -c 'ls cache/reports 2>/dev/null || true'").split()


def draw_region(button: tuple[int, int], region: tuple[int, int, int, int]) -> None:
    """Opens the reading panel, taps the region row, and drags the box once the box layer is up."""
    adb("shell", f"input swipe {button[0]} {button[1]} {button[0]} {button[1]} 1500")
    time.sleep(1)
    row = node_centre("text", REGION_BUTTON) or fail("the reading panel never showed the region row")
    adb("shell", f"input tap {row[0]} {row[1]}")
    # The layer shows only once the frame it is drawn over is captured.
    for _ in range(10):
        time.sleep(1)
        if _box_layer_visible():
            break
    else:
        fail("the box layer never showed")
    left, top, right, bottom = region
    adb("shell", f"input swipe {left} {top} {right} {bottom} 600")


def let_go(button: tuple[int, int]) -> None:
    """Lets the kept box go from the reading panel, so the region row draws a box again (#582)."""
    clear_overlay(button)
    adb("shell", f"input swipe {button[0]} {button[1]} {button[0]} {button[1]} 1500")
    time.sleep(1)
    row = node_centre("text", LET_GO_BUTTON) or fail("the reading panel never showed the row that lets the box go")
    adb("shell", f"input tap {row[0]} {row[1]}")
    time.sleep(1)


def run_until_ended(start: Callable[[], object]) -> None:
    """Runs [start], which begins a page or a region, and waits for the service to log that it ended."""
    # logcat -T takes the device's own clock in this format, not an epoch.
    since = adb("shell", "date '+%m-%d %H:%M:%S.000'").strip()
    start()
    deadline = time.time() + PAGE_TIMEOUT_S
    ended = []
    while not ended:
        if time.time() > deadline:
            fail(f"the page did not finish within {PAGE_TIMEOUT_S} s")
        time.sleep(2)
        log = adb("logcat", "-d", "-T", since, "-s", "OverlayService:*")
        ended = [line for line in log.splitlines() if PAGE_ENDED.search(line)]
    print(ended[-1])
    if " E OverlayService" in ended[-1]:
        fail("the page failed, so it has no report")


def translate(page: str, out: Path, regions: list[tuple[int, int, int, int]], after_page: bool = False) -> None:
    page_id = page_on_device(page)
    adb("shell", f"am force-stop {PHOTOS}")
    adb("shell", f"am start -a android.intent.action.VIEW -d content://media/external/images/media/{page_id} -p {PHOTOS}")
    time.sleep(4)

    x, y = floating_button()
    clear_overlay((x, y))
    if after_page or not regions:
        run_until_ended(lambda: adb("shell", f"input tap {x} {y}"))
    for index, region in enumerate(regions):
        # The page before is dismissed, so the box is drawn over the bare screen it was translated from.
        time.sleep(3)
        clear_overlay((x, y))
        if index > 0:
            let_go((x, y))
        run_until_ended(lambda: draw_region((x, y), region))

    time.sleep(3)
    out.mkdir(parents=True, exist_ok=True)
    (out / "done.png").write_bytes(adb_bytes("exec-out", "screencap", "-p"))

    # A hold dismisses the drawn page and opens the reading panel.
    button = None
    for _ in range(3):
        adb("shell", f"input swipe {x} {y} {x} {y} 1500")
        time.sleep(1)
        button = node_centre("text", REPORT_BUTTON)
        if button:
            break
    if not button:
        fail("the reading panel never showed the report button")
    before = set(reports())
    adb("shell", f"input tap {button[0]} {button[1]}")
    for _ in range(10):
        time.sleep(1)
        new = [name for name in reports() if name not in before]
        if new:
            break
    else:
        fail("no new report appeared")
    adb("shell", "input keyevent KEYCODE_BACK")
    time.sleep(1)
    clear_overlay((x, y))
    if regions:
        let_go((x, y))

    report = adb_bytes("exec-out", "run-as", APP, "cat", f"cache/reports/{new[-1]}")
    zipfile.ZipFile(io.BytesIO(report)).extractall(out)
    print(f"{new[-1]} -> {out}")
    print_bubbles(load(out))


def load(report_dir: Path) -> dict:
    return json.loads((report_dir / "page.json").read_text())


def describe(bubble: dict | None) -> str:
    if bubble is None:
        return "-"
    # Reports from before #366 have no confidence.
    confidence = bubble.get("ocrConfidence")
    score = "" if confidence is None else f" p={confidence:.3f}" + (" SKIPPED" if bubble["skipped"] else "")
    dropped = " (dropped)" if bubble.get("ocrDropped") else ""
    return f"#{bubble['id']} {bubble['ocrText']!r}{score}{dropped} -> {bubble['translation']!r}{layout(bubble)}"


def layout(bubble: dict) -> str:
    """Font size, line count and shape of the drawn translation; reports from before #529 have none."""
    typeset = bubble.get("typeset")
    if not typeset:
        return ""
    cut = " ELLIPSIZED" if ellipsized(typeset) else ""
    # Reports from before #615 do not say whether the box grew.
    grown = " GROWN" if typeset.get("grown") else ""
    return f" [{typeset['fontSize']:.0f}px {len(typeset['lines'])}l {typeset['shape'] or 'rect'}{grown}{cut}]"


def ellipsized(typeset: dict) -> bool:
    return bool(typeset["lines"]) and typeset["lines"][-1].endswith("\u2026")


def coverage(page: dict) -> str:
    if "answerCoverage" not in page:
        return ""
    return f"answers={page['answerCoverage']} unanswered={page['unansweredIds']} "


def summary(page: dict) -> str:
    drawn = [b["typeset"] for b in page["bubbles"] if b.get("typeset")]
    if not drawn:
        return coverage(page) + "no typeset recorded"
    sizes = [t["fontSize"] for t in drawn]
    cut = sum(ellipsized(t) for t in drawn)
    grown = sum(bool(t.get("grown")) for t in drawn)
    return (f"{coverage(page)}font {min(sizes):.1f}-{max(sizes):.1f}px, median {statistics.median(sizes):.1f}px, "
            f"{grown} of {len(drawn)} boxes grown, {cut} ellipsized, "
            f"typeset {page['timings'].get('typesetMs', '-')} ms")


def bounds(bubble: dict) -> str:
    return "[" + ",".join(str(int(v)) for v in bubble["bounds"]) + "]"


def print_bubbles(page: dict) -> None:
    print(f"{coverage(page)}recalled={page['recalled']} bubbles={len(page['bubbles'])}")
    # Reports from before #575 have no boxes.
    for index, box in enumerate(page.get("boxes", [])):
        print(f"box {index} {bounds(box)} found={box['found']}")
    for bubble in page["bubbles"]:
        found_in = f" (box {bubble['box']})" if "box" in bubble else ""
        print(f"{bounds(bubble):24} {describe(bubble)}{found_in}")


def centre(bubble: dict) -> tuple[float, float]:
    left, top, right, bottom = bubble["bounds"]
    return (left + right) / 2, (top + bottom) / 2


def compare(first: Path, second: Path) -> None:
    a, b = load(first)["bubbles"], load(second)["bubbles"]
    unmatched = list(b)
    print(f"A={first} ({len(a)} bubbles)  B={second} ({len(b)} bubbles)")
    for bubble in a:
        ax, ay = centre(bubble)
        twin = min(unmatched, key=lambda o: abs(centre(o)[0] - ax) + abs(centre(o)[1] - ay), default=None)
        if twin is not None and abs(centre(twin)[0] - ax) + abs(centre(twin)[1] - ay) > 16:
            twin = None
        if twin is not None:
            unmatched.remove(twin)
        if twin is None:
            status = "ONLY IN A"
        else:
            status = "same OCR" if twin["ocrText"] == bubble["ocrText"] else "OCR CHANGED"
        print(f"{bounds(bubble):24} {status}\n  A {describe(bubble)}\n  B {describe(twin)}")
    for bubble in unmatched:
        print(f"{bounds(bubble):24} ONLY IN B\n  A -\n  B {describe(bubble)}")
    print(f"A: {summary(load(first))}\nB: {summary(load(second))}")


def main(args: list[str]) -> None:
    regions: list[tuple[int, int, int, int]] = []
    after_page = False
    while args and args[0] in ("--region", "--after-page"):
        if args[0] == "--after-page":
            after_page, args = True, args[1:]
            continue
        if len(args) < 2 or not re.fullmatch(r"\d+,\d+,\d+,\d+", args[1]):
            sys.exit(__doc__)
        left, top, right, bottom = (int(v) for v in args[1].split(","))
        regions, args = regions + [(left, top, right, bottom)], args[2:]
    if len(args) == 3 and args[0] == "--compare" and not regions and not after_page:
        compare(Path(args[1]), Path(args[2]))
    elif len(args) == 2 and not args[0].startswith("-") and (regions or not after_page):
        translate(args[0], Path(args[1]), regions, after_page)
    else:
        sys.exit(__doc__)


if __name__ == "__main__":
    main(sys.argv[1:])
