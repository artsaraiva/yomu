import unittest

from dialogue_eval import cases, evaluate


class DialogueTest(unittest.TestCase):
    def test_only_glossary_cases_change_and_original_readings_survive(self):
        rows = list(cases())
        pairs = [(r["page"], r["source"], r["input"]) for r in rows if r["glossary"]]
        self.assertEqual({1, 2}, {p for p, _, _ in pairs})
        self.assertTrue(all("Koharu" in text or "Aobane" in text for _, _, text in pairs))
        self.assertTrue(all(source != text for _, source, text in pairs))
        self.assertTrue(all(r["source"] == r["input"] for r in rows if not r["glossary"]))

    def test_names_are_checked_separately_from_whether_a_reply_arrived(self):
        results = list(evaluate(lambda line, seed: "Koharu" if seed == 7 else "", [7, 19]))
        self.assertEqual(len(list(cases())) * 2, len(results))
        self.assertTrue(any(r["answered"] and r["names_match"] is False for r in results))
        self.assertTrue(any(r["names_match"] is True for r in results))
        self.assertTrue(any(r["names_match"] is None for r in results))
        self.assertFalse(any(r["answered"] for r in results if r["seed"] == 19))
