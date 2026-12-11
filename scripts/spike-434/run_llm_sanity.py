"""Spike #434: Sanity-check Yomu's default LLM (Qwen2.5 1.5B Q4_K_M) on real KO and ZH OCR pages.

Feeds real OCR reads (Hayai v2.7 for Korean; PP-OCRv6 for Chinese) from Pepper&Carrot E06P01 and E11P01
through Yomu's exact parameterized IdKeyedPage prompt and BatchReplyGrammar GBNF using desktop llama-cli.
Checks EN and PT-BR targets for refusals, script residue, truncation, and translation sense.
"""
import json
import math
import os
import re
import subprocess
import tempfile

REPO = os.environ.get('YOMU_REPO', '/Users/ctw04928/Documents/Projects/personal-projects/yomu-manga-translation-app')
WORK = os.environ['SPIKE_WORK']
OUT = os.path.join(WORK, 'out')
MODEL = os.path.join(REPO, 'scripts/speed-fixtures/models/llm/qwen25_1.5b_instruct_q4_k_m.gguf')


def line_limit(source: str, growth: float = 3.1) -> int:
    return min(2000, max(160, math.ceil(2 * growth * len(source))))


def build_grammar(bubbles, growth=3.1):
    limits = [line_limit(text, growth) for _, text in bubbles]
    rule_name = lambda lim: 'line' if lim == 160 else f'line-{lim}'
    root = ' '.join(f'"[{bid}] " {rule_name(lim)} "\\n"' for (bid, _), lim in zip(bubbles, limits)) + '?'
    defs = ''.join(f'{rule_name(lim)} ::= [^\\r\\n\\[]{{1,{lim}}}\n' for lim in dict.fromkeys(limits))
    return f'root ::= {root}\n{defs}'


def build_prompt(source_name, target_name, bubbles):
    lines = [
        f'Translate each {source_name} line to {target_name}. Keep the [id] tag before each line. Panels are separated by ---.'
    ]
    for bid, text in bubbles:
        lines.append(f'[{bid}] {text}')
    return '\n'.join(lines)


def run_llama(prompt, grammar):
    with tempfile.NamedTemporaryFile('w', suffix='.gbnf', delete=False, encoding='utf-8') as gf:
        gf.write(grammar)
        gpath = gf.name
    try:
        # Match Qwen2.5 chatml format and Yomu's deterministic low-temp sampling
        cmd = [
            'llama-cli',
            '-m', MODEL,
            '-c', '2048',
            '-n', '512',
            '--temp', '0.1',
            '--top-p', '0.9',
            '--seed', '42',
            '--grammar-file', gpath,
            '--no-display-prompt',
            '--single-turn',
            '-p', prompt,
        ]
        res = subprocess.run(cmd, capture_output=True, text=True, timeout=120)
        return res.stdout.strip(), res.returncode, res.stderr[-400:]
    finally:
        os.unlink(gpath)


def has_residue(text, lang):
    if lang == 'ko':
        return bool(re.search(r'[\uAC00-\uD7A3\u1100-\u11FF\u3130-\u318F]', text))
    return bool(re.search(r'[\u4E00-\u9FFF\u3400-\u4DBF]', text))


def main():
    dets = {r['key']: r for r in (json.loads(l) for l in open(os.path.join(OUT, 'detections.jsonl')))}
    ocrs = [json.loads(l) for l in open(os.path.join(OUT, 'ocr_benchmark.jsonl'))]

    cases = [
        ('ko_pc', 'kr_E06P01', 'ko', 'Korean', 'hayai', 0.85, 3.1),
        ('ko_pc', 'kr_E11P01', 'ko', 'Korean', 'hayai', 0.85, 3.1),
        ('zh_hans_pc', 'cn_E06P01', 'zh', 'Chinese', 'ppv6_db', 0.85, 4.0),
        ('zh_hans_pc', 'cn_E11P01', 'zh', 'Chinese', 'ppv6_db', 0.85, 4.0),
    ]

    report = []
    for subset, page, lang, source_name, arm, conf_min, growth in cases:
        # Sort boxes top-to-bottom, left-to-right (L->R reading order)
        page_rows = [r for r in ocrs if r['subset'] == subset and dets[r['key']]['page'] == page]
        page_rows.sort(key=lambda r: (round(dets[r['key']]['box'][1] / 120), dets[r['key']]['box'][0]))
        bubbles = []
        for idx, r in enumerate(page_rows, 1):
            if r[arm]['conf'] >= conf_min and r[arm]['text'].strip():
                bubbles.append((idx, r[arm]['text'].strip()))

        for target_name in ['English', 'Brazilian Portuguese']:
            prompt = build_prompt(source_name, target_name, bubbles)
            grammar = build_grammar(bubbles, growth=growth)
            out, rc, err = run_llama(prompt, grammar)
            # Strip llama-cli banner/spinner prefix (e.g. "|   [1] ...") and extract [id] lines after prompt echo
            reply_lines = []
            in_reply = False
            for raw_ln in out.splitlines():
                cleaned = re.sub(r'^[|\\/\-\s]+', '', raw_ln).strip()
                if raw_ln.startswith('|   ') or raw_ln.startswith('/   ') or raw_ln.startswith('-   ') or raw_ln.startswith('\\   '):
                    in_reply = True
                if in_reply and re.match(r'^\[\d+\]\s+', cleaned):
                    reply_lines.append(cleaned)
                elif in_reply and cleaned.startswith('[ Prompt:'):
                    break
            residue = [ln for ln in reply_lines if has_residue(ln, lang)]
            entry = {
                'page': page, 'source': source_name, 'target': target_name, 'arm': arm,
                'n_in': len(bubbles), 'n_out': len(reply_lines), 'n_residue': len(residue),
                'rc': rc, 'inputs': bubbles, 'outputs': reply_lines,
            }
            report.append(entry)
            print(f'=== {page} ({source_name} -> {target_name}, arm={arm}) | {len(reply_lines)}/{len(bubbles)} lines | residue={len(residue)} ===')
            for (bid, src) in bubbles:
                matched = next((ln for ln in reply_lines if ln.startswith(f'[{bid}] ')), '<MISSING>')
                print(f'  [{bid}] SRC: {src}')
                print(f'       TRN: {matched}')
            print()

    with open(os.path.join(OUT, 'llm_sanity.json'), 'w', encoding='utf-8') as f:
        json.dump(report, f, ensure_ascii=False, indent=2)


if __name__ == '__main__':
    main()
