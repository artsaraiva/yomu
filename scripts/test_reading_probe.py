import copy
import unittest
from unittest.mock import Mock

from reading_probe import preview


class ReadingProbeTest(unittest.TestCase):
    def setUp(self):
        self.page = dict(
            settings=dict(sourceLanguage="JAPANESE", targetLanguage="ENGLISH"),
            bubbles=[dict(id=i, ocrText="いてーよ", translation="Wait") for i in [3, 5]],
        )

    def test_confirmed_change_affects_one_input_and_leaves_the_report_intact(self):
        snapshot = copy.deepcopy(self.page)
        translate = Mock(return_value="Ouch!")
        result = preview(self.page, 5, "痛いよ", True, translate)
        translate.assert_called_once_with("痛いよ")
        self.assertEqual(5, result["id"])
        self.assertEqual("いてーよ", result["ocrText"])
        self.assertEqual("Wait", result["translation"])
        self.assertEqual("Ouch!", result["preview"])
        self.assertEqual(snapshot, self.page)

    def test_correcting_a_name_does_not_replace_an_identical_reading_elsewhere(self):
        for bubble in self.page["bubbles"]:
            bubble.update(ocrText="小春です", translation="I'm Haru.")
        original = copy.deepcopy(self.page)
        infer = Mock(return_value="I'm Koharu.")
        result = preview(self.page, 3, "こはるです", True, infer)
        infer.assert_called_once_with("こはるです")
        self.assertEqual((3, "I'm Koharu."), (result["id"], result["preview"]))
        self.assertEqual(original, self.page)

    def test_no_inference_without_confirmation_or_a_valid_selection(self):
        translate = Mock()
        for selected, text, confirmed in [(5, "痛い", False), (20, "痛い", True), (5, " ", True)]:
            with self.assertRaises(ValueError):
                preview(self.page, selected, text, confirmed, translate)
        self.page["settings"]["targetLanguage"] = "SPANISH"
        with self.assertRaises(ValueError):
            preview(self.page, 5, "痛い", True, translate)
        translate.assert_not_called()
