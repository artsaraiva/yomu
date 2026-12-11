# Yomu reads Korean and Mandarin Chinese in addition to Japanese

**Status:** accepted, 2026-12-11. Decides [#434](https://github.com/artsaraiva/yomu/issues/434) on the evidence of [`docs/research/source-languages-ko-zh.md`](../research/source-languages-ko-zh.md) and spike `spike-434`.

Yomu widens its source-language scope beyond Japanese to add **Korean** (manhwa and webtoons) and **Mandarin Chinese** (Simplified and Traditional manhua), shipped in two stages:

1. **Korean first**, read with the already-shipped **Hayai OCR v2.7** ([ADR-0024](0024-hayai-ocr-reader.md)) — zero extra OCR download.
2. **Mandarin Chinese second**, read with **PP-OCRv6** (`PP-OCRv6_tiny_det` + `PP-OCRv6_small_rec`, ~22 MB on-demand pack, Apache-2.0) behind an `OcrReader` abstraction.

Western comics remain out of scope for this ADR, though Stage 2's PP-OCRv6 recognizer already covers Latin scripts so adding them later needs no new OCR model.

## What was looked at

Full tables and corpus provenance are in [`docs/research/source-languages-ko-zh.md`](../research/source-languages-ko-zh.md) (Part D). The desktop scripts live on tag `spike-434`.

- **Detection ([ADR-0020](0020-rtdetr-text-detector.md)).** Shipped `rtdetr_v4s_int8.onnx` recalled **20/20 (100%)** speech and narration bubbles across 8 phone-aspect (`800×1760`) vertical-scroll webtoon viewports with 0 merges on chained bubbles and 0 false positives, **0/8 false positives** on MIT-licensed Korean webtoon SFX panels (`WARD-Webtoon-SFX-dataset`) under `text_free >= 0.50`, and clean recall across 16 real full-color Korean and Simplified Chinese comic pages (Pepper&Carrot E06 & E11, CC-BY 4.0) at ~67 ms/page on desktop CPU. No detector change is needed.
- **OCR — Korean.** On 46 real hand-lettered Korean comic bubbles (`ko_pc`), shipped Hayai v2.7 scored **4.90% raw CER (76% exact)** against **19.79% raw CER (41% exact)** for `korean_PP-OCRv5_mobile_rec` + `PP-OCRv6_tiny_det`. On 6 dark/gradient webtoon bubbles (`ko_colored`), Hayai scored **0.00% CER (6/6 exact)** against 2.41% for PP-OCRv5 + DBNet and **56.02%** for PP-OCRv5 + heuristic ink-row projection.
- **OCR — Mandarin Chinese.** On 45 real Simplified Chinese bubbles (`zh_hans_pc`), Hayai v2.7 scored **11.27% CER (47% exact)** — and **18.55% (0/6 exact)** on long captions — frequently substituting Japanese/Traditional kanji at >0.90 confidence past the 0.85 gate. **`PP-OCRv6_tiny_det` (1.7 MB) + `PP-OCRv6_small_rec` (20.2 MB)** scored **0.93% raw / 0.49% no-punct CER (96% exact, 43/45)** on real Simplified Chinese, **100%** on long Simplified and horizontal Traditional Chinese, and **90%** on vertical R→L Traditional Chinese, at **3.6× faster** CPU latency than Hayai (14.3 ms vs. 51.4 ms median). Heuristic ink-row projection failed at **90.8% CER (0/10)** on vertical Traditional Chinese.
- **Translation models.** Both current ladder rungs (`Qwen3.5 0.8B` and `Qwen2.5 1.5B`, [ADR-0026](0026-recommend-a-model-from-a-curated-ladder.md)) plus `Qwen3 4B 2507`, `Ministral 3`, and `Hy-MT2 1.8B` name Korean and Chinese in maker docs; only `CAT-Translate 0.8B / 1.4B` are Japanese-only. On desktop `llama-cli`, `Qwen2.5 1.5B` translated real Chinese pages cleanly into English and Brazilian Portuguese, but broke into romanized repetition loops on dense Korean dialogue (`kr_E11P01`), whereas `Qwen3 4B 2507` translated the same Korean page cleanly in both targets.

## How it works

- **Explicit `SourceLanguage` is the single source of truth.** `JAPANESE` (default), `KOREAN`, and `CHINESE` — no `"Auto"` mode. Prompts always name the chosen source language (Japanese prompts remain byte-identical to today's baselines), and the active OCR reader is derived from `SourceLanguage` rather than stored as an independent preference.
- **Source-aware script gates.** `readsAs(sourceLanguage)` and `deadTranslationReason(text, sourceLanguage)` match Kana+Kanji for Japanese, Hangul (`U+AC00–U+D7A3`, Jamo) for Korean, and Hanzi (`Character.UnicodeScript.HAN`, covering BMP + Extension B) for Chinese, keeping the `latinCount <= scriptCount` guard against Android UI labels. For Korean on Hayai, this also filters rare katakana hallucinations on stylized Hangul.
- **Reading direction.** `ContextAssembler` takes `ReadingDirection` (`RIGHT_TO_LEFT` default for Japanese, `LEFT_TO_RIGHT` default for Korean and Chinese), plus a `Reading direction` override in Settings › Advanced (`Auto`, `Right to left`, `Left to right`) for layouts such as R→L Traditional Chinese print manhua.
- **LLM compatibility.** Source-language eligibility follows the same strict maker-named-list rule as `CONTEXT.md`'s `Language label`: `CAT-Translate` (Japanese-only) as well as `Gemma 4` and `Ternary-Bonsai` (no maker-published named language list) are gated to `JAPANESE` only; switching to Korean or Chinese while on an ineligible model offers the recommended model (`LanguageSwitch.Offer`). `MINISTRAL_SYSTEM_MESSAGE` is parameterized by source and target language. `BatchReplyGrammar` bumps `TRANSLATION_GROWTH` from `3.1` to `4.0` for Chinese to reflect denser Hanzi-to-Latin expansion. Small-phone Korean rungs (`Qwen3.5 0.8B / 2B`, `Hy-MT2 1.8B`) will be checked before Stage 1 locks the ladder behavior.
- **Persistence and recall.** `PageSettings` adds `sourceLanguage` (updating both Page Recall and Page Report). `TranslationEntity` already has a `sourceLanguage` column — no Room migration is needed. The private Cloud backend (`yomu-private`) accepts an optional `sourceLanguage` field defaulting to `"ja"` for backward compatibility with older APKs.
- **Stage 2 OCR (`CHINESE`).** `OcrEngine` sits behind an `OcrReader` interface (`HayaiOcrReader` for JA/KO; `CtcLineOcrReader` with `PP-OCRv6_tiny_det` + `PP-OCRv6_small_rec` for ZH). Vertical columns (`H > 1.5 W`) rotate 90° CCW before CTC decode; Chinese lines join with `""`. Both ONNX files and an extracted plain UTF-8 `dict.txt` are hosted in Yomu's own Apache-2.0 pin (`artsaraiva/pp-ocrv6-zh-onnx`, [ADR-0014](0014-quantization-deliverables-and-revision-pinning.md)), bundled into Setup's Reading kit when the reader picks Chinese during first-run Setup, or downloaded on demand from Chrome (respecting the metered-network warning) and managed automatically with no separate delete UI. If switching to Chinese needs both an LLM switch and the ~22 MB OCR pack, Chrome shows one combined offer dialog; from the overlay, an unavailable or undownloaded source uses `OverlayService`'s `openApp` deep-link to jump straight to that offer, and once downloaded the overlay hot-swaps `OcrReader` live under the pipeline mutex.
- **UI surfaces.** Home and Settings keep one `Language` row (`"${source} → ${target}"`) opening a two-section `LanguageSheet` (`Read from` above `Translate into`) that stays open on tap so both can be changed in one visit (closing only when an offer/download dialog opens or on dismiss). First-run Setup stays 3 steps (adding `Read from`, default `Japanese`, to Step 1). The overlay reading panel unfolds `Read from` above `Translate into` and clears any drawn page on switch. `BubbleCard` labels original text with the page's actual `Source language`, `Recent` always shows `"${source} → ${target}"`, and `NameGlossarySettings` uses source-neutral wording with a Korean base-stem tip. `Custom model`s and Network/Cloud translators continue to bypass curated phone-model language blocks.

## Licence

- **Hayai OCR v2.7** (`artsaraiva/hayai-ocr-v2.7-onnx`): Apache-2.0 (already shipped, [ADR-0024](0024-hayai-ocr-reader.md)).
- **PP-OCRv6** (`PaddlePaddle/PP-OCRv6_tiny_det_onnx`, `PaddlePaddle/PP-OCRv6_small_rec_onnx`): Apache-2.0. Both are official first-party PaddlePaddle ONNX exports (re-hosted or pinned to exact commit SHAs per ADR-0014).
- Proprietary mobile OCRs (Google ML Kit Text Recognition v2) and non-permissive licences (Surya Open RAIL-M) are excluded under [ADR-0019](0019-yomu-is-agpl-open-source.md).

## Considered Options

- **Use Hayai v2.7 for all three languages (Path A for ZH too).** Rejected for Chinese: 11.3–18.6% CER with high-confidence Japanese-kanji hallucinations on Simplified Chinese is below reading quality.
- **Use `korean_PP-OCRv5_mobile_rec` for Korean (fork #446's choice).** Rejected: 4× worse raw CER than shipped Hayai v2.7 on real hand-lettered Korean bubbles (19.79% vs. 4.90%), plus an extra 13 MB download.
- **Heuristic ink-row projection instead of `PP-OCRv6_tiny_det`.** Rejected: fails on dark/colored webtoon bubbles (56% CER) and vertical Traditional Chinese (90.8% CER). `PP-OCRv6_tiny_det` costs 1.7 MB.
- **"Auto" as the default source language.** Rejected: drops `"Japanese"` from prompts (breaking CAT and baseline prompts) and creates two sources of truth between OCR selection and prompt wording.

## Consequences

- `CONTEXT.md` and `AGENTS.md` update Yomu's scope from *"Japanese → six targets"* to *"Japanese, Korean and Mandarin Chinese → six targets"* once Stage 1 merges (and `CONTEXT.md` adds `Source language` beside `Target language`).
- Stage 1 (Korean) delivers full manhwa/webtoon reading with **0 MB** extra download and establishes all multi-source plumbing for Stage 2 (Mandarin Chinese).
- Dark-gutter Korean webtoons do not split into separate panels in `PaperMask` (`luminance >= 200`); single-column webtoons still order cleanly top-to-bottom as one panel, logged as a known limitation rather than a blocker.
- Exact-substring Name Glossary matching works cleanly on Korean bare stems (e.g., `철수` inside `철수가`/`철수를`), provided readers and Cloud name suggestions store stems rather than inflected forms.
