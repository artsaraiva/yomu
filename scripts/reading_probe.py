"""Preview a reader-confirmed Japanese input for one English bubble through a local model.

Only the confirmed text goes to the loopback server. Discarding the preview undoes
the change. The original report, artwork, glossary and adjacent bubbles stay intact.
"""
import argparse
import json
from collections.abc import Callable
from pathlib import Path

from dialogue_eval import INSTRUCTIONS, translate


def preview(page: dict, bubble_id: int, text: str, confirmed: bool, infer: Callable[[str], str]) -> dict:
    settings = page["settings"]
    if settings.get("sourceLanguage") != "JAPANESE" or settings.get("targetLanguage") != "ENGLISH":
        raise ValueError("This probe supports Japanese to English only.")
    matches = [row for row in page["bubbles"] if row["id"] == bubble_id]
    if len(matches) != 1 or not matches[0].get("ocrText"):
        raise ValueError("Choose one bubble with a recorded reading.")
    if not confirmed or not text.strip():
        raise ValueError("Confirm a nonempty reading before translating.")
    bubble = matches[0]
    return dict(id=bubble_id, ocrText=bubble["ocrText"], translation=bubble.get("translation"),
                input=text, preview=infer(text))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("report", type=Path)
    parser.add_argument("bubble", type=int)
    parser.add_argument("reading")
    parser.add_argument("--confirm", action="store_true", help="send only this reading to the local model")
    parser.add_argument("--prompt", required=True, choices=INSTRUCTIONS)
    parser.add_argument("--port", type=int, default=8080)
    parser.add_argument("--seed", type=int, default=7)
    args = parser.parse_args()
    try:
        result = preview(json.loads(args.report.read_text(encoding="utf-8")), args.bubble, args.reading,
                         args.confirm, lambda text: translate(text, args.seed, args.prompt, args.port))
    except ValueError as error:
        parser.error(str(error))
    print(json.dumps(result, ensure_ascii=False))
