import runpy
import unittest
from pathlib import Path
from unittest.mock import Mock, patch


draw_region = runpy.run_path(str(Path(__file__).with_name("page-report.py")))["draw_region"]
PANEL = '<node package="com.yomu.app" text="Translate part of the screen" bounds="[10,10][50,30]" />'
TITLE = '<node package="com.yomu.app" text="Drag a box over the text" bounds="[10,10][50,30]" />'
LEGACY = ('<node package="com.yomu.app" content-desc="Drag a box over the text · '
          'Start away from the edge · Tap to cancel" bounds="[0,0][1080,2400]" />')


class RegionPromptTest(unittest.TestCase):
    def setUp(self):
        self.adb = Mock()
        self.enterContext(patch.dict(draw_region.__globals__, adb=self.adb, time=Mock()))

    def show(self, nodes: str):
        def respond(*args: str) -> str:
            if args == ("shell", "cat /sdcard/page-report-ui.xml"):
                return f"<displays>{PANEL}{nodes}</displays>"
            return ""
        self.adb.side_effect = respond

    def test_drag_starts_for_the_split_title_or_legacy_description(self):
        for prompt in [TITLE + '<node text="Start away from the screen edge" />', LEGACY]:
            with self.subTest(prompt=prompt):
                self.adb.reset_mock()
                self.show(prompt)
                draw_region((40, 90), (50, 60, 200, 300))
                self.adb.assert_called_with("shell", "input swipe 50 60 200 300 600")

    def test_other_windows_cannot_start_a_drag(self):
        self.show((TITLE + LEGACY).replace("com.yomu.app", "other.reader"))
        with self.assertRaisesRegex(SystemExit, "the box layer never showed"):
            draw_region((40, 90), (50, 60, 200, 300))
