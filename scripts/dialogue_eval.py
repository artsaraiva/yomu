"""Replay original manga-style lines against a local llama-server. Print one JSON row per reply.

Start llama-server with one slot and the model's chat template, then use
python3 scripts/dialogue_eval.py --prompt index --port 8080 > replies.jsonl
Run again with each candidate. Compare the meaning notes by hand, blind to the model.
The name check only looks for literal spellings. A nonempty reply can still be wrong.
"""
import argparse
import http.client
import json
import re
from collections.abc import Callable, Iterator

# Newly written dialogue, independent of the pages used for prompt tuning.
LINES = [
    (1, "小春、切符を二枚買ってくれる？", "Ask Koharu to buy two tickets."),
    (1, "青羽病院までは歩いて十分です。", "It takes ten minutes on foot to Aobane Hospital."),
    (1, "先に乗っちゃダメだよ。", "Warn someone against boarding first."),
    (1, "三時間寝たのは兄で、僕は二時間だけ。", "Older brother slept three hours, speaker only two."),
    (1, "いてえっ！足を踏むなよ！", "Pain and a request to stop stepping on the speaker’s foot."),
    (1, "ガタンッ", "A sudden clunk."),
    (2, "青羽病院の小春です。", "Koharu introduces herself from Aobane Hospital."),
    (2, "小春にはまだ言わないでください。", "Politely request that Koharu not be told yet."),
    (2, "あと五分じゃ間に合わないよ。", "Five more minutes will not be enough."),
    (2, "空いてるとこに座っていいよ。", "Give permission to sit in any open spot."),
    (2, "まだ帰ってないって？", "Ask in surprise whether someone still hasn’t gone home."),
    (2, "先生が来るまで、ここにいて。", "Ask the listener to stay here until the teacher or doctor arrives."),
]
NAMES = {"小春": "Koharu", "青羽病院": "Aobane Hospital"}
INSTRUCTIONS = {
    "index": "请将以下文本翻译为英语，直接输出翻译结果，不要进行任何解释。",
    "manga": "请将以下日语漫画对白翻译为英语，直接输出翻译结果，不要进行任何解释。",
    "hy": ("Translate the following text into English. Note that you should only output the "
           "translated result without any additional explanation:"),
}


def cases() -> Iterator[dict]:
    for page, source, meaning in LINES:
        names = [name for term, name in NAMES.items() if term in source]
        for enabled in ([False, True] if names else [False]):
            line = source
            if enabled:
                for term, name in NAMES.items():
                    line = line.replace(term, name)
            yield dict(page=page, source=source, input=line, glossary=enabled, names=names, meaning=meaning)


def evaluate(translate: Callable[[str, int], str], seeds: list[int]) -> Iterator[dict]:
    for seed in seeds:
        for case in cases():
            reply = translate(case["input"], seed).strip()
            matches = [bool(re.search(r"\b" + re.escape(name) + r"\b", reply)) for name in case["names"]]
            yield dict(**case, seed=seed, reply=reply, answered=bool(reply),
                       names_match=all(matches) if matches else None)


def translate(line: str, seed: int, prompt: str, port: int) -> str:
    """One independent line with a fixed seed and no shared prompt cache."""
    message = dict(role="user", content=INSTRUCTIONS[prompt] + "\n\n" + line)
    params = dict(temperature=0.7, top_p=0.6, top_k=20, repeat_penalty=1.05) if prompt == "hy" else dict(temperature=0)
    payload = dict(messages=[message], seed=seed, max_tokens=128, cache_prompt=False,
                   chat_template_kwargs={"enable_thinking": False}, **params)
    conn = http.client.HTTPConnection("127.0.0.1", port, timeout=120)
    try:
        conn.request("POST", "/v1/chat/completions", json.dumps(payload), {"Content-Type": "application/json"})
        response = conn.getresponse()
        if response.status != 200:
            raise RuntimeError(f"Local model returned HTTP {response.status}")
        return json.load(response)["choices"][0]["message"].get("content") or ""
    finally:
        conn.close()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--prompt", required=True, choices=INSTRUCTIONS)
    parser.add_argument("--port", type=int, default=8080)
    parser.add_argument("--seeds", nargs="+", type=int, default=[7, 19])
    args = parser.parse_args()
    for row in evaluate(lambda line, seed: translate(line, seed, args.prompt, args.port), args.seeds):
        print(json.dumps(dict(**row, prompt=args.prompt), ensure_ascii=False), flush=True)
