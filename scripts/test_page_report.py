import runpy
import unittest
from pathlib import Path


summary = runpy.run_path(str(Path(__file__).with_name("page-report.py")))["summary"]


class CoverageTest(unittest.TestCase):
    def test_older_reports_do_not_claim_that_a_request_was_made(self):
        self.assertEqual("no typeset recorded", summary({"bubbles": []}))

    def test_partial_report_lists_missing_ids_even_without_typesetting(self):
        page = dict(bubbles=[], answerCoverage="PARTIAL", unansweredIds=[2, 5])
        self.assertEqual("answers=PARTIAL unanswered=[2, 5] no typeset recorded", summary(page))

    def test_complete_report_retains_the_font_summary(self):
        text = dict(fontSize=16, lines=["Good morning"])
        page = dict(bubbles=[dict(typeset=text)], timings={}, answerCoverage="COMPLETE", unansweredIds=[])
        self.assertIn("answers=COMPLETE unanswered=[] font 16.0-16.0px", summary(page))
