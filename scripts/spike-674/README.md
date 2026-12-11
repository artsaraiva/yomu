# Spike #674 — Korean dialogue check on Hy-MT2 1.8B and Qwen3.5 0.8B / 2B

Desktop harness for `artsaraiva/yomu#674` (part of `#673`, ADR-0027).

## What it tests

Runs five curated Yomu catalog models through `/opt/homebrew/bin/llama-cli` on 4 real Korean comic pages from Pepper&Carrot (CC-BY 4.0: `kr_E06P01`, `kr_E06P03`, `kr_E11P01`, `kr_E11P02`, 26 dialogue bubbles total) into **English** and **Brazilian Portuguese**, matching each model's exact Yomu call shape, prompt format, non-thinking template flag (`--reasoning off`), and maker sampling defaults from `LlmModelCatalog.kt` and `LlamaTranslationBridge.kt`:

| Model | GGUF | Call shape | Prompt | Maker sampling |
|---|---|---|---|---|
| `Qwen2.5 1.5B Instruct` | `qwen25_1.5b_instruct_q4_k_m.gguf` | id-keyed batch (GBNF) | `idKeyedPagePrompt` | `temp=0.2, top_k=40, top_p=0.9` |
| `Qwen3.5 0.8B` | `qwen35_0.8b_q4_k_m.gguf` | per-line | `translationOnlyPrompt` | `temp=1.0, top_k=20, top_p=1.0, presence=2.0` |
| `Qwen3.5 2B` | `qwen35_2b_q4_k_m.gguf` | id-keyed batch (GBNF) | `idKeyedPagePrompt` | `temp=1.0, top_k=20, top_p=1.0, presence=2.0` |
| `Hy-MT2 1.8B` | `hy_mt2_1.8b_q4_k_m.gguf` | per-line | `hyMt2Prompt` | `temp=0.7, top_k=20, top_p=0.6, repeat=1.05` |
| `Qwen3 4B Instruct 2507` | `qwen3_4b_instruct_2507_q4_k_m.gguf` | id-keyed batch (GBNF) | `idKeyedPagePrompt` | `temp=0.7, top_k=20, top_p=0.8` |

## Usage

Download the pinned GGUFs from `ModelManager.kt` into a temporary directory outside the repo (never commit GGUFs), then run:

```bash
python3 scripts/spike-674/run_korean_llms.py \
  --models-dir /path/to/spike-674/models \
  --fixtures-dir scripts/speed-fixtures/models/llm \
  --out-dir /path/to/spike-674/out
```

Outputs `results.json` (structured per-line records + timings) and `report.md` (full line-by-line dump alongside Pepper&Carrot English reference lines for manual eye review).
