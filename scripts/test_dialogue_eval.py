import json
import unittest
from unittest.mock import patch

from dialogue_eval import cases, evaluate, translate


class DialogueTest(unittest.TestCase):
    @patch("dialogue_eval.http.client.HTTPConnection")
    def test_local_request_uses_the_selected_seed_and_returns_only_the_reply(self, connect):
        connection = connect.return_value
        response = connection.getresponse.return_value
        response.status = 200
        response.read.return_value = b'{"choices":[{"message":{"content":"Hello!"}}]}'
        self.assertEqual("Hello!", translate("こんにちは", 19, "index", 9000))
        connect.assert_called_once_with("127.0.0.1", 9000, timeout=120)
        method, path, body, _ = connection.request.call_args.args
        self.assertEqual(("POST", "/v1/chat/completions"), (method, path))
        data = json.loads(body)
        self.assertEqual(19, data["seed"])
        self.assertEqual(0, data["temperature"])
        self.assertFalse(data["cache_prompt"])
        self.assertTrue(data["messages"][0]["content"].endswith("こんにちは"))
        connection.close.assert_called_once()

    @patch("dialogue_eval.http.client.HTTPConnection")
    def test_failed_local_request_is_not_counted_as_an_answer(self, connect):
        connection = connect.return_value
        connection.getresponse.return_value.status = 503
        with self.assertRaisesRegex(RuntimeError, "503"):
            translate("こんにちは", 7, "hy", 8080)
        connection.close.assert_called_once()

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
