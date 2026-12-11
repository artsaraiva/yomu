#!/usr/bin/env python3
"""Spike #674: Check Hy-MT2 1.8B and Qwen3.5 0.8B/2B on Korean comic dialogue.

Compares all five models on desktop llama-cli using Yomu's exact catalog prompt
format, call shape (page-batch GBNF vs. per-line), non-thinking chat template
flag, and maker sampling defaults (LlmModelCatalog.kt / LlamaTranslationBridge.kt):

  - Qwen2.5 1.5B Instruct (default, Ladder Rung 2) — id-keyed batch
  - Qwen3.5 0.8B          (Ladder Rung 1)          — per-line
  - Qwen3.5 2B                                     — id-keyed batch
  - Hy-MT2 1.8B                                    — per-line (hyMt2Prompt)
  - Qwen3 4B Instruct 2507                         — id-keyed batch

Evaluates 4 real Korean comic pages from Pepper&Carrot (CC-BY 4.0) into English
and Brazilian Portuguese, measuring Hangul residue, repetition/romanized loops,
and desktop generation tok/s, and dumps every translated line for manual review.
"""
from __future__ import annotations

import argparse
import json
import math
import os
import re
import statistics
import subprocess
import tempfile
import time
from dataclasses import dataclass
from pathlib import Path

DEFAULT_LLAMA_CLI = "/opt/homebrew/bin/llama-cli"
DEFAULT_SEED = 42
CONTEXT_TOKENS = 2048
MAX_BATCH_OUTPUT = 768
MAX_LINE_OUTPUT = 256
LINE_LIMIT_FLOOR = 160
TRANSLATION_GROWTH = 3.1
LLAMA_MAX_REPETITION = 2000

TARGETS = ["English", "Brazilian Portuguese"]

# Clean Korean transcripts extracted directly from official Pepper&Carrot CC-BY 4.0 SVGs:
#   https://www.peppercarrot.com/0_sources/ep06_The-Potion-Contest/lang/kr/E06P01.svg
#   https://www.peppercarrot.com/0_sources/ep06_The-Potion-Contest/lang/kr/E06P03.svg
#   https://www.peppercarrot.com/0_sources/ep11_The-Witches-of-Chaosah/lang/kr/E11P01.svg
#   https://www.peppercarrot.com/0_sources/ep11_The-Witches-of-Chaosah/lang/kr/E11P02.svg
# Official English lines are included as human-review reference only (never sent to models).
PAGES: list[dict] = [
    {
        "page": "kr_E06P01",
        "source_svg": "ep06_The-Potion-Contest/lang/kr/E06P01.svg",
        "bubbles": [
            (1, "에이 씨, 또 창문을 열어놓고 잠들었나봐...", "Oh shoot, I fell asleep with the window open, again..."),
            (2, "...너무 바람이 많이 부네...", "...it's so windy..."),
            (3, "...근데 창문 사이로 왜 코모나가 보이는 거지?", "...and why can I see Komona through the window?"),
            (4, "코모나!", "KOMONA!"),
            (5, "포션 대회!", "The Potion Contest!"),
            (6, "내가 실수로... 실수로 잠들었나 봐!", "I must've... must've accidentally fallen asleep!"),
            (7, "...근데...", "...but?"),
            (8, "여기가 어디야?!?", "Where am I?!?"),
        ],
    },
    {
        "page": "kr_E06P03",
        "source_svg": "ep06_The-Potion-Contest/lang/kr/E06P03.svg",
        "bubbles": [
            (1, "이게 뭐야 ?!!", "WHAT?!!"),
            (2, "코모나 시장으로서, 포션 대회의 개최를... 선언합니다!", "As Mayor of Komona, I declare the potion contest... Open!"),
            (3, "첫째 포션 대회의 참가자로 4명의 마녀를 초대한 것을 영광스럽게 생각합니다", "I am honored to welcome four witches as participants of the first potion contest."),
            (4, "코모나 포션 대회", "Komona Potion Contest"),
            (5, "큰 박수 부탁드립니다!", "Please give a huge round of applause!"),
        ],
    },
    {
        "page": "kr_E11P01",
        "source_svg": "ep11_The-Witches-of-Chaosah/lang/kr/E11P01.svg",
        "bubbles": [
            (1, "후추, 넌 우리 카오사의 수치야.", "Pepper, you bring shame to Chaosah."),
            (2, "카옌 말이 맞아, 모름지기 카오사의 마녀라면 공포와 충성과 존경을 명령해야 하는 법이야.", "Cayenne is right, a witch of Chaosah worth the title must command fear, obedience and respect."),
            (3, "... 근데 넌, 넌 차랑 컵케익을 주잖아, 우리 악마들한테까지도 말이지*...", "... while you, you offer tea and cupcakes, even to our demons*..."),
            (4, "그렇지만...", "But..."),
            (5, "...대모님 ...", "...godmothers..."),
            (6, "* 제 8화: 후추의 생일 잔치 참고.", "* See episode 8: Pepper's Birthday Party."),
        ],
    },
    {
        "page": "kr_E11P02",
        "source_svg": "ep11_The-Witches-of-Chaosah/lang/kr/E11P02.svg",
        "bubbles": [
            (1, "후추야, 네가 재능이 있는 건 알지만, 넌 우리의 유일한 후계자이기도 해.", "Pepper, you are certainly talented, but you are also our only successor."),
            (2, "너를 비열한 카오사의 진정한 마녀로 만들어주는 게 우리의 임무야.", "It is our duty to make you a true, mean witch of Chaosah."),
            (3, "하지만... 전 비열해지기 싫어요! 그건 ...그건 모두에게 나쁜...", "But... I don't want to be mean! It's... it's bad for everyone..."),
            (4, "조용!", "SILENCE!"),
            (5, "... 안 그러면 네 모든 힘을 빼앗을 테다!", "... or we'll revoke all of your powers!"),
            (6, "그럼 넌 다시 다람쥐 꼬리 숲에 사는 꼬맹이 바보 고아가 될 테지.", "And you'll once more become the little idiot orphan of Squirrel's End."),
            (7, "이제부턴 커민이 널 따라다니면서 네 수련을 도와주고 우리에게 상황 보고를 할 거다.", "Cumin will shadow you from now on to help train you and update us with your progress."),
        ],
    },
]


@dataclass(frozen=True)
class ModelSpec:
    key: str
    display_name: str
    gguf_name: str
    size_bytes: int
    id_keyed_batch: bool
    prompt_mode: str  # "TRANSLATION_ONLY" | "HY_MT2"
    temp: float
    top_k: int
    top_p: float
    repeat_penalty: float
    presence_penalty: float
    repeat_last_n: int = 64
    from_fixtures: bool = False


MODELS: list[ModelSpec] = [
    ModelSpec(
        key="qwen25_1.5b",
        display_name="Qwen2.5 1.5B Instruct",
        gguf_name="qwen25_1.5b_instruct_q4_k_m.gguf",
        size_bytes=986_048_768,
        id_keyed_batch=True,
        prompt_mode="TRANSLATION_ONLY",
        temp=0.2,
        top_k=40,
        top_p=0.9,
        repeat_penalty=1.0,
        presence_penalty=0.0,
        from_fixtures=True,
    ),
    ModelSpec(
        key="qwen35_0.8b",
        display_name="Qwen3.5 0.8B",
        gguf_name="qwen35_0.8b_q4_k_m.gguf",
        size_bytes=532_517_120,
        id_keyed_batch=False,
        prompt_mode="TRANSLATION_ONLY",
        temp=1.0,
        top_k=20,
        top_p=1.0,
        repeat_penalty=1.0,
        presence_penalty=2.0,
    ),
    ModelSpec(
        key="qwen35_2b",
        display_name="Qwen3.5 2B",
        gguf_name="qwen35_2b_q4_k_m.gguf",
        size_bytes=1_280_835_840,
        id_keyed_batch=True,
        prompt_mode="TRANSLATION_ONLY",
        temp=1.0,
        top_k=20,
        top_p=1.0,
        repeat_penalty=1.0,
        presence_penalty=2.0,
    ),
    ModelSpec(
        key="hy_mt2_1.8b",
        display_name="Hy-MT2 1.8B",
        gguf_name="hy_mt2_1.8b_q4_k_m.gguf",
        size_bytes=1_133_080_448,
        id_keyed_batch=False,
        prompt_mode="HY_MT2",
        temp=0.7,
        top_k=20,
        top_p=0.6,
        repeat_penalty=1.05,
        presence_penalty=0.0,
    ),
    ModelSpec(
        key="qwen3_4b_2507",
        display_name="Qwen3 4B Instruct 2507",
        gguf_name="qwen3_4b_instruct_2507_q4_k_m.gguf",
        size_bytes=2_497_281_120,
        id_keyed_batch=True,
        prompt_mode="TRANSLATION_ONLY",
        temp=0.7,
        top_k=20,
        top_p=0.8,
        repeat_penalty=1.0,
        presence_penalty=0.0,
        from_fixtures=True,
    ),
]


def line_limit(source: str, growth: float = TRANSLATION_GROWTH) -> int:
    return min(LLAMA_MAX_REPETITION, max(LINE_LIMIT_FLOOR, math.ceil(2 * growth * len(source))))


def build_batch_grammar(bubbles: list[tuple[int, str, str]]) -> str:
    limits = [line_limit(src) for _, src, _ in bubbles]
    rule_name = lambda lim: "line" if lim == LINE_LIMIT_FLOOR else f"line-{lim}"
    root = " ".join(f'"[{bid}] " {rule_name(lim)} "\\n"' for (bid, _, _), lim in zip(bubbles, limits)) + "?"
    defs = "".join(f"{rule_name(lim)} ::= [^\\r\\n\\[]{{1,{lim}}}\n" for lim in dict.fromkeys(limits))
    return f"root ::= {root}\n{defs}"


def build_batch_prompt(target: str, bubbles: list[tuple[int, str, str]]) -> str:
    lines = [
        f"Translate each Korean line to {target}. Keep the [id] tag before each line. Panels are separated by ---."
    ]
    for bid, src, _ in bubbles:
        lines.append(f"[{bid}] {src}")
    return "\n".join(lines)


def build_per_line_prompt(prompt_mode: str, target: str, src: str) -> str:
    if prompt_mode == "HY_MT2":
        return (
            f"Translate the following text into {target}. Note that you should only output the "
            f"translated result without any additional explanation:\n\n{src}"
        )
    return (
        f"Translate the target Korean manga text into natural {target}. Return only the translation.\n"
        f"No introductions, explanations, labels, or added quotes. Preserve meaning and tone.\n"
        f"Target text (translate this only):\n"
        f"{src}"
    )


def parse_llama_output(stdout: str, prompt: str) -> tuple[str, float | None, float | None]:
    """Extract reply text and prompt/generation tok/s from llama-cli --simple-io output."""
    prompt_tps = None
    gen_tps = None
    m_tps = re.search(
        r"\[\s*Prompt:\s*([\d.]+)\s*t/s\s*\|\s*Generation:\s*([\d.]+)\s*t/s\s*\]",
        stdout,
    )
    if m_tps:
        prompt_tps = float(m_tps.group(1))
        gen_tps = float(m_tps.group(2))

    # Reply sits after "> <prompt>\n\n" (or "> <truncated prompt> ... (truncated)\n\n")
    # and before "\n\n[ Prompt:" (or "\n\nExiting...").
    marker = f"> {prompt}\n\n"
    idx = stdout.find(marker)
    if idx != -1:
        body = stdout[idx + len(marker) :]
    else:
        gt_idx = stdout.find("\n> ")
        after_gt = stdout[gt_idx + 3 :] if gt_idx != -1 else stdout
        trunc_marker = " ... (truncated)\n\n"
        t_idx = after_gt.find(trunc_marker)
        if t_idx != -1:
            body = after_gt[t_idx + len(trunc_marker) :]
        else:
            sep_idx = after_gt.find("\n\n")
            body = after_gt[sep_idx + 2 :] if sep_idx != -1 else after_gt

    if m_tps:
        cut = body.find(m_tps.group(0))
        if cut != -1:
            body = body[:cut]
    else:
        cut = body.rfind("Exiting...")
        if cut != -1:
            body = body[:cut]

    return body.strip(), prompt_tps, gen_tps


def run_llama(
    llama_cli: str,
    model_path: Path,
    spec: ModelSpec,
    prompt: str,
    max_tokens: int,
    grammar: str | None = None,
    seed: int = DEFAULT_SEED,
) -> dict:
    gpath = None
    try:
        cmd = [
            llama_cli,
            "-m", str(model_path),
            "-c", str(CONTEXT_TOKENS),
            "-n", str(max_tokens),
            "--temp", str(spec.temp),
            "--top-k", str(spec.top_k),
            "--top-p", str(spec.top_p),
            "--repeat-penalty", str(spec.repeat_penalty),
            "--presence-penalty", str(spec.presence_penalty),
            "--repeat-last-n", str(spec.repeat_last_n),
            "--seed", str(seed),
            "--reasoning", "off",
            "--no-warmup",
            "--no-display-prompt",
            "--single-turn",
            "--simple-io",
            "--show-timings",
            "-p", prompt,
        ]
        if grammar is not None:
            with tempfile.NamedTemporaryFile("w", suffix=".gbnf", delete=False, encoding="utf-8") as gf:
                gf.write(grammar)
                gpath = gf.name
            cmd.extend(["--grammar-file", gpath])

        t0 = time.monotonic()
        res = subprocess.run(
            cmd,
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
            timeout=180,
        )
        wall_ms = round((time.monotonic() - t0) * 1000)
        reply, prompt_tps, gen_tps = parse_llama_output(res.stdout, prompt)
        return {
            "reply": reply,
            "returncode": res.returncode,
            "prompt_tps": prompt_tps,
            "gen_tps": gen_tps,
            "wall_ms": wall_ms,
            "stderr_tail": res.stderr.strip()[-300:] if res.stderr else "",
        }
    finally:
        if gpath and os.path.exists(gpath):
            os.unlink(gpath)


HANGUL_RE = re.compile(r"[\uAC00-\uD7A3\u1100-\u11FF\u3130-\u318F]")
THINK_RE = re.compile(r"</?think>", re.IGNORECASE)


def has_hangul(text: str) -> bool:
    return bool(HANGUL_RE.search(text))


def looks_like_loop(text: str, source: str) -> bool:
    """Flag obvious token/phrase repetition loops or cap-hitting bloat."""
    if not text:
        return False
    # Repeated 3+ word n-gram or 4+ identical consecutive words
    if re.search(r"\b(\w+(?:\s+\w+){0,4})\b(?:\s*[,;:\-]?\s*\1\b){3,}", text, re.IGNORECASE):
        return True
    # Excessively long output relative to Korean source (likely cap-running loop)
    if len(text) >= max(145, int(len(source) * 5.0)):
        return True
    return False


def resolve_model_path(spec: ModelSpec, models_dir: Path, fixtures_dir: Path) -> Path:
    candidates = [models_dir / spec.gguf_name, fixtures_dir / spec.gguf_name]
    if spec.from_fixtures:
        candidates.reverse()
    for p in candidates:
        if p.exists():
            return p
    raise FileNotFoundError(f"Missing GGUF for {spec.key}: tried {[str(c) for c in candidates]}")


def parse_batch_lines(reply: str, expected_ids: list[int]) -> dict[int, str]:
    parsed: dict[int, str] = {}
    for raw in reply.splitlines():
        m = re.match(r"^\s*\[(\d+)\]\s*(.*)$", raw)
        if m:
            bid = int(m.group(1))
            if bid in expected_ids and bid not in parsed:
                parsed[bid] = m.group(2).strip()
    return parsed


def main() -> None:
    parser = argparse.ArgumentParser(description="Spike #674 Korean small-LLM check")
    parser.add_argument("--models-dir", type=Path, required=True, help="Directory holding downloaded GGUFs")
    parser.add_argument(
        "--fixtures-dir",
        type=Path,
        default=Path("/Users/ctw04928/Documents/Projects/personal-projects/yomu-manga-translation-app/scripts/speed-fixtures/models/llm"),
        help="Directory holding existing speed-fixture GGUFs (Qwen2.5 1.5B, Qwen3 4B)",
    )
    parser.add_argument("--out-dir", type=Path, required=True, help="Output directory for results.json and report.md")
    parser.add_argument("--llama-cli", default=DEFAULT_LLAMA_CLI)
    parser.add_argument("--only", default="", help="Comma-separated model keys to run (default: all 5)")
    parser.add_argument("--seed", type=int, default=DEFAULT_SEED)
    args = parser.parse_args()

    args.out_dir.mkdir(parents=True, exist_ok=True)
    selected_keys = {k.strip() for k in args.only.split(",") if k.strip()}
    specs = [m for m in MODELS if not selected_keys or m.key in selected_keys]

    all_results: list[dict] = []

    for spec in specs:
        model_path = resolve_model_path(spec, args.models_dir, args.fixtures_dir)
        print(f"\n=== {spec.display_name} ({model_path.name}, {'batch' if spec.id_keyed_batch else 'per-line'}) ===", flush=True)
        model_entry = {
            "key": spec.key,
            "display_name": spec.display_name,
            "gguf_name": spec.gguf_name,
            "size_bytes": spec.size_bytes,
            "call_shape": "batch" if spec.id_keyed_batch else "per-line",
            "prompt_mode": spec.prompt_mode,
            "sampling": {
                "temp": spec.temp,
                "top_k": spec.top_k,
                "top_p": spec.top_p,
                "repeat_penalty": spec.repeat_penalty,
                "presence_penalty": spec.presence_penalty,
                "repeat_last_n": spec.repeat_last_n,
                "seed": args.seed,
            },
            "runs": [],
        }

        for target in TARGETS:
            for page_obj in PAGES:
                page_name = page_obj["page"]
                bubbles = page_obj["bubbles"]
                expected_ids = [b[0] for b in bubbles]

                lines_out: list[dict] = []
                gen_tps_samples: list[float] = []
                total_wall_ms = 0
                raw_reply = ""

                if spec.id_keyed_batch:
                    prompt = build_batch_prompt(target, bubbles)
                    grammar = build_batch_grammar(bubbles)
                    r = run_llama(args.llama_cli, model_path, spec, prompt, MAX_BATCH_OUTPUT, grammar=grammar, seed=args.seed)
                    raw_reply = r["reply"]
                    total_wall_ms = r["wall_ms"]
                    if r["gen_tps"] is not None:
                        gen_tps_samples.append(r["gen_tps"])
                    by_id = parse_batch_lines(raw_reply, expected_ids)
                    for bid, src, ref_en in bubbles:
                        tr = by_id.get(bid, "")
                        lines_out.append({
                            "id": bid,
                            "source": src,
                            "ref_en": ref_en,
                            "translation": tr,
                            "hangul_residue": has_hangul(tr),
                            "think_leak": bool(THINK_RE.search(tr)),
                            "auto_loop": looks_like_loop(tr, src),
                            "empty": not bool(tr),
                        })
                else:
                    raw_parts = []
                    for bid, src, ref_en in bubbles:
                        prompt = build_per_line_prompt(spec.prompt_mode, target, src)
                        r = run_llama(args.llama_cli, model_path, spec, prompt, MAX_LINE_OUTPUT, grammar=None, seed=args.seed)
                        tr = " ".join(r["reply"].splitlines()).strip()
                        raw_parts.append(f"[{bid}] {tr}")
                        total_wall_ms += r["wall_ms"]
                        if r["gen_tps"] is not None:
                            gen_tps_samples.append(r["gen_tps"])
                        lines_out.append({
                            "id": bid,
                            "source": src,
                            "ref_en": ref_en,
                            "translation": tr,
                            "hangul_residue": has_hangul(tr),
                            "think_leak": bool(THINK_RE.search(tr)),
                            "auto_loop": looks_like_loop(tr, src),
                            "empty": not bool(tr),
                        })
                    raw_reply = "\n".join(raw_parts)

                med_tps = round(statistics.median(gen_tps_samples), 1) if gen_tps_samples else None
                hangul_cnt = sum(1 for x in lines_out if x["hangul_residue"])
                loop_cnt = sum(1 for x in lines_out if x["auto_loop"])
                empty_cnt = sum(1 for x in lines_out if x["empty"])
                print(
                    f"  {page_name} -> {target:20s} | {len(lines_out)-empty_cnt}/{len(lines_out)} filled | "
                    f"hangul={hangul_cnt} loop={loop_cnt} | gen={med_tps} t/s | wall={total_wall_ms}ms",
                    flush=True,
                )
                model_entry["runs"].append({
                    "page": page_name,
                    "target": target,
                    "gen_tps_median": med_tps,
                    "gen_tps_samples": gen_tps_samples,
                    "wall_ms": total_wall_ms,
                    "raw_reply": raw_reply,
                    "lines": lines_out,
                })

        all_results.append(model_entry)

    json_path = args.out_dir / "results.json"
    with open(json_path, "w", encoding="utf-8") as f:
        json.dump(all_results, f, ensure_ascii=False, indent=2)

    md_path = args.out_dir / "report.md"
    with open(md_path, "w", encoding="utf-8") as f:
        f.write("# Spike #674 — Korean Dialogue Small-LLM Output Dump\n\n")
        for m in all_results:
            all_tps = [s for run in m["runs"] for s in run["gen_tps_samples"]]
            med_tps = round(statistics.median(all_tps), 1) if all_tps else None
            f.write(
                f"## {m['display_name']} (`{m['gguf_name']}`, {m['size_bytes'] / (1024**2):.0f} MiB, "
                f"{m['call_shape']}, {m['prompt_mode']}, median {med_tps} tok/s)\n\n"
            )
            for run in m["runs"]:
                f.write(f"### {run['page']} → {run['target']} (gen {run['gen_tps_median']} tok/s)\n\n")
                for ln in run["lines"]:
                    flags = []
                    if ln["empty"]:
                        flags.append("EMPTY")
                    if ln["hangul_residue"]:
                        flags.append("HANGUL")
                    if ln["auto_loop"]:
                        flags.append("LOOP")
                    if ln["think_leak"]:
                        flags.append("THINK")
                    flag_str = f" **[{', '.join(flags)}]**" if flags else ""
                    f.write(f"- **[{ln['id']}]** `KO:` {ln['source']}\n")
                    f.write(f"  - `REF:` {ln['ref_en']}\n")
                    f.write(f"  - `OUT:` {ln['translation']}{flag_str}\n")
                f.write("\n")

    print(f"\nWrote {json_path} and {md_path}")


if __name__ == "__main__":
    main()
