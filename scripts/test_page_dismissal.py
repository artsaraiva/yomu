import runpy
import unittest
from pathlib import Path
from unittest.mock import Mock, call, patch


clear_overlay = runpy.run_path(str(Path(__file__).with_name("page-report.py")))["clear_overlay"]


class PageDismissalTest(unittest.TestCase):
    def clear(self, drawn: list[bool], panels: list[tuple[int, int] | None]) -> list:
        adb = Mock()
        with patch.dict(clear_overlay.__globals__, adb=adb, time=Mock(),
                        page_drawn=Mock(side_effect=drawn), node_centre=Mock(side_effect=panels)):
            clear_overlay((80, 90))
        return adb.call_args_list

    def test_drawn_page_is_cleared_without_tapping_the_translation_button(self):
        gestures = self.clear([True, False], [None, (30, 40), None])
        self.assertEqual([call("shell", "input swipe 80 90 80 90 1500"),
                          call("shell", "input tap 30 40")], gestures)

    def test_open_panel_is_closed_and_bare_page_is_untouched(self):
        self.assertEqual([call("shell", "input tap 30 40")], self.clear([False], [(30, 40), None]))
        self.assertEqual([], self.clear([False], [None]))
