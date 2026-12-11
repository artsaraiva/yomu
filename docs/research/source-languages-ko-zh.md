# Source languages beyond Japanese: Korean and Mandarin Chinese (research #434)

Desk research and codebase audit, 2026-12-11, for `artsaraiva/yomu#434`. Per the latest scope note on #434, this investigation covers **Korean (manhwa / webtoons)** and **Mandarin Chinese (manhua — Simplified and Traditional)** as input (source) languages; Western comics are deferred to a later pass.

**What was verified, and what was not run.**

- **Codebase audit (verified on disk):** Every path and line reference below was read directly from `yomu-manga-translation-app` at `1505e4b` and `yomu-private` at `4bb449e`.
- **Shipped Hayai tokenizer (verified on disk):** Token counts and script coverage for Yomu's currently shipped OCR reader come from inspecting `scripts/speed-fixtures/models/vision/hayai_tokenizer.json`, whose `.url` file pins the exact file downloaded by `ModelManager.kt` (`artsaraiva/hayai-ocr-v2.7-onnx@faa0433`).
- **External models and docs (verified via primary sources):** Architectures, sizes, licences, language lists, and prompt specs were checked against official Hugging Face model cards, GitHub repositories, technical reports, and official vendor documentation. No code or design was copied from iBog's fork (#446, per ADR-0021 / CLA policy).
- **Desktop Phase 0 spike (run on 2026-12-11, `spike-434`):** RT-DETR v4-s detector recall, head-to-head OCR (`Hayai v2.7` vs. `PP-OCRv5` vs. `PP-OCRv6` vs. ink-row projection), and `Qwen2.5 1.5B` / `Qwen3 4B 2507` LLM sanity checks were executed on desktop CPU (Apple Silicon, ONNX Runtime 1.32.0, `llama-cli` b9430). See [Part D](#part-d-phase-0-empirical-spike-results-spike-434). Nothing here ran on a phone or emulator yet.

---

## Short answer

1. **The single biggest finding: Yomu already ships a CJK+EN OCR model.** Issue #434 and the fork (#446) were written when Yomu shipped Japanese-only `manga-ocr-base-2025`. Since ADR-0024 (2026-11-25), Yomu ships **`Hayai OCR v2.7 Supernova`** (`artsaraiva/hayai-ocr-v2.7-onnx`, 199 MB, Apache-2.0). Its primary Hugging Face card explicitly targets **Japanese, Chinese (Simplified & Traditional), Korean, and English**, reading multi-line horizontal and vertical crops in a single pass with no line detector. Inspecting the shipped `hayai_tokenizer.json` confirms **6,271 Hangul BPE tokens (39.2% of the 16,000-token vocabulary)** — including **4,027 space-prefixed Hangul tokens** (native Korean spacing) — and **4,963 CJK ideograph tokens** (69/77 strict Traditional-only probe characters are single tokens, vs. 31/77 strict Simplified-only probe characters; byte-level BPE can still emit the rest via multi-byte tokens, but Simplified Chinese accuracy and token count are unmeasured).
2. **That turns the #434 desktop spike into a high-leverage fork in the road:**
   - **Path A (Hayai v2.7 passes on KO + ZH-Hans + ZH-Hant):** Yomu adds **zero new OCR models, zero CTC runtime, zero line splitter, and zero per-language OCR download/swap UX**. Implementation is **Medium (~6–8 focused PRs)**.
   - **Path B (Hayai v2.7 underperforms on Simplified Chinese and/or Korean):** Yomu adds a CTC line-recognition path using **PP-OCRv5/v6 Apache-2.0 ONNX** (`PP-OCRv5_mobile_rec` ~16.5 MB or `PP-OCRv6_small_rec` ~20.2 MB for Chinese; `korean_PP-OCRv5_mobile_rec` ~13.5 MB for Korean) paired with a tiny learned line detector (**`PP-OCRv6_tiny_det` ~1.8 MB** or **`PP-OCRv5_mobile_det` ~4.8 MB**, Apache-2.0) rather than heuristic ink-row projection, which breaks on full-color webtoons and vertical Traditional Chinese. Implementation is **Large (~14–18 focused PRs)**.
3. **Detection (`ogkalu/comic-text-and-bubble-detector` RT-DETR v4-s, ADR-0020) already targets manga, webtoons, and manhua.** Its card reports ~11k training images across all four formats. Because Yomu captures a single phone viewport (~1:2.2 aspect ratio) rather than a full 20,000 px webtoon strip, the 640×640 stretch behaves similarly to phone manga captures; the open risk is recall on small horizontal Hangul/Hanzi bubbles and unboxed narration over color art under the 0.50 `text_free` floor.
4. **The codebase currently blocks Korean at the script filter and hardcodes `"Japanese"` in 19+ runtime and UI sites across both repos.**
   - `TranslationEngine.kt:38,60-63` (`readsAsJapanese()` and `deadTranslationReason()`) checks a `CJK` regex covering kana + BMP kanji only — **it drops 100% of Hangul reads** before translation and misses Hangul residue in failed replies.
   - `ContextAssembler.kt:77-93` hardcodes right-to-left column/bubble order and `PaperMask.kt:9` assumes white paper gutters (`luminance >= 200`), which misses dark-gutter webtoons.
   - `LlamaTranslationBridge.kt`, `IdKeyedPage.kt`, `LlmModelCatalog.kt` (`MINISTRAL_SYSTEM_MESSAGE`), and `yomu-private`'s `TranslationProvider.kt` / `CloudTranslationSlot.kt` / `PageRequest.kt` hardcode `"Japanese"` in prompts and omit `sourceLanguage` from `TranslatablePage` and `POST /v1/translate`.
5. **The curated LLM ladder already supports Korean and Chinese.** Both current ladder rungs (`Qwen3.5 0.8B` and `Qwen2.5 1.5B`, ADR-0026) explicitly list Korean and Chinese in maker documentation. Only **`CAT-Translate 0.8B` and `1.4B`** are strictly Japanese↔English and must be gated out when source ≠ Japanese. `Gemma 4 E2B/E4B` and `Ternary-Bonsai 4B/8B` do not name a language list in maker docs (same rule as `CONTEXT.md`'s `Language label`).
6. **Go / No-Go verdict (updated after Phase 0 desktop spike, [Part D](#part-d-phase-0-empirical-spike-results-spike-434)):** **GO — via a two-stage hybrid plan:**
   - **Stage 1 (Korean first — Path A, M / 6–8 PRs, 0 MB extra OCR):** Shipped `Hayai OCR v2.7` **decisively beats** `korean_PP-OCRv5_mobile_rec` on real hand-lettered Korean comic bubbles (**4.90% vs. 19.79% raw CER**, **76% vs. 41% exact**) and dark/colored webtoon bubbles (**0.00% vs. 2.41% CER**, while ink-row projection collapsed to **56.02%**). RT-DETR v4-s hits **100% recall (20/20)** on phone-aspect webtoon viewports with **0/8 false positives** on Korean webtoon SFX panels. One caveat found by the LLM check: `Qwen2.5 1.5B` (the current default) looped into romanized Korean on dense Korean dialogue whereas `Qwen3 4B 2507` translated it cleanly — check `Hy-MT2 1.8B` and `Qwen3.5 0.8B/2B` before choosing the small-phone Korean rung.
   - **Stage 2 (Mandarin Chinese — Path B, +7–8 PRs, ~22 MB on-demand pack):** Shipped `Hayai OCR v2.7` **fails** on Simplified Chinese (**11.27% CER / 47% exact** on real bubbles; **18.55% / 0/6 exact** on long captions, hallucinating Japanese kanji at >0.90 confidence). **`PP-OCRv6_tiny_det` (1.7 MB) + `PP-OCRv6_small_rec` (20.2 MB)** crushes it (**0.93% raw / 0.49% no-punct CER, 96% exact** on real Simplified Chinese; **100% exact** on long Simplified & horizontal Traditional; **90% exact** on vertical Traditional; **3.6× faster** than Hayai), and its 50-language vocabulary also covers Latin/Western comics later for **0 MB extra download**. `Qwen2.5 1.5B` translates Chinese cleanly into both English and Brazilian Portuguese.

---

## Part A: Yomu codebase audit

Verified against `yomu-manga-translation-app@1505e4b` and `yomu-private@4bb449e`.

### 1. Detection (`BubbleDetector`, `OnnxRuntime`, `BubbleRenderBox`, ADR-0020)

| Component | Current behaviour (`file:line`) | Impact for Korean / Chinese |
|---|---|---|
| Detector pin | `ogkalu/comic-text-and-bubble-detector@16e8a62`, `detector-v4-s_int8.onnx` (11.1 MB, Apache-2.0) — `ModelManager.kt:68-79` | Trained on ~11k manga, webtoon, manhua, and Western comic images (ADR-0020). Keep the same detector slot unless the recall spike fails. |
| Input resize | Plain stretch to 640×640 RGB/255, `orig_target_sizes = [width, height]` — `OnnxRuntime.kt:20-21, 136-145` | Yomu captures one phone viewport (e.g., 1080×2400 or 1280×2856), never a full stitched webtoon strip, so aspect ratio is ~1:2.2 just like manga in a reader app. Stretched boxes still need recall verification on small horizontal Korean/Chinese lines. |
| Classes & floors | `0 = bubble`, `1 = text_bubble` (reader threshold, default `0.25f`), `2 = text_free` (`maxOf(threshold, 0.5f)`) — `OnnxRuntime.kt:225-242`, `BubbleDetector.kt:22` | Webtoons and color manhua use unboxed narration/thoughts over painted backgrounds (`text_free`) far more often than black-and-white manga. Verify whether the 0.50 `text_free` floor drops real narration or keeps colored SFX. |
| NMS & balloon matching | IoU NMS `0.80f`, containment suppression `0.90f` with #370 swallow swap; balloons NMS'd separately and matched at `0.90f` containment — `BubbleDetector.kt:23-35, 97-159` | Language-agnostic. Note: chained horizontal webtoon bubbles stacked closely vertically could trip `0.90f` containment if a box spans two bubbles; check during spike. |
| Render box flood fill | White interior fill at `WHITE_LUMINANCE = 235` inside `balloonBox`, falling back to 6%-inset ellipse when leaked or non-white, else `glyphBox` — `BubbleRenderBox.kt:11, 55-105` | Full-color webtoons frequently use tinted, dark, or gradient bubbles. When luminance ≤ 235, `balloonInterior` already falls back cleanly to the inscribed ellipse of `balloonBox` (`:101-105`). If `balloonBox` is null on a colored/borderless bubble, it falls back to `glyphBox` (`:67`), which is acceptable. |

### 2. OCR, script filtering, and model storage

| Component | Current behaviour (`file:line`) | Impact for Korean / Chinese |
|---|---|---|
| OCR contract | `OcrEngine` is tightly coupled to Hayai's 4-file Seq2Seq+KV-cache layout: `loadModel(prefillPath, decodePath, tokenizerPath, positionsPath)` (`OcrEngine.kt:40-47`), `extractText(Bitmap)` (`:54-77`), greedy decode capped at `MAX_LENGTH = 128` tokens (`OcrDecoding.kt:7, 20-33`), `ByteLevelVocab` (`ByteLevelVocab.kt:11-46`). | **Path A:** `OcrEngine` needs zero architectural changes — only check whether `MAX_LENGTH = 128` truncates long Simplified Chinese captions if Simplified chars take 2–3 byte tokens each. **Path B:** Extract an `OcrReader` interface behind `OcrEngine` (or `PipelineModule.kt:68-70`) with `HayaiOcrReader` and `CtcLineOcrReader` (line detector + crop-to-48px-height + CTC greedy decode + dictionary file). |
| `ModelPaths` & service lifecycle | `ModelPaths` hardcodes 4 Hayai fields (`ModelPaths.kt:3-9`). `OverlayService.onCreate()` resolves `readingSelection.selected(ModelType.OCR)` **once** at service start (`OverlayService.kt:228-237`), and `preferenceListener` (`:122-133`) does **not** watch `PREF_OCR_MODEL` or source language. | **Path A:** No change to `ModelPaths` or `OverlayService` model loading. **Path B:** `ModelPaths` must support variable OCR file bundles (e.g., sealed `OcrModelSpec`), and `OverlayService` must hot-swap/reload `OcrEngine` under `TranslationPipeline.inference` mutex (`TranslationPipeline.kt:84, 137`) when source language changes mid-session. |
| `ModelManager` & `ReadingModelSelection` | `ModelManager.REGISTRY` holds one `ModelType.OCR` row (`hayai_ocr_v2.7`, `isRequired = true`) plus `additionalFiles()` (`ModelManager.kt:80-91, 350-372`). `ModelSlotSelection` treats `ModelType.OCR` as a single slot (`ModelSlotSelection.kt:56-68, 89-90`). | **Path B only:** Add pinned Apache-2.0 ONNX entries for KO/ZH recognizers (+ shared tiny line detector) with SHA-256 checksums and immutable `/resolve/<sha>/` URLs (ADR-0014). Keep Japanese (or the user's chosen initial source) in setup; download additional OCR packs on demand when switching source language, reusing the existing `pending` download flow (`ModelSlotSelection.kt:41, 200-213`). |
| Readable-text filter (**critical bug for KO**) | `BubbleReads.kt:42` gates every OCR read with `result.text.readsAsJapanese()`, defined in `TranslationEngine.kt:38, 54, 60-63`: `CJK = Regex("[぀-ヺヽ-ヿ㐀-䶿一-鿿豈-﫿ｦ-ﾟ]")`; keeps reads where `cjkCount > 0 && latinCount <= cjkCount`. | **Drops 100% of Korean Hangul reads** (Hangul syllables `U+AC00–U+D7A3`, Jamo `U+1100–U+11FF`, Compat Jamo `U+3130–U+318F` are absent from `CJK`). Chinese BMP Hanzi (`一-鿿`) matches `CJK` today, but rare Traditional Hanzi in CJK Extension B (`U+20000–U+2A6DF`) do not. Must become source-language-aware: e.g., `readsAs(sourceLanguage)` checking Hangul for KO, Hanzi (BMP + surrogate-pair Ext B or `Character.UnicodeScript.HAN`) for ZH, and Kana+Kanji for JA — while keeping the `latinCount <= scriptCount` guard from ADR-0020 to exclude Android UI labels. |
| Confidence gate | `OcrEngine.MIN_CONFIDENCE = 0.85f` (`OcrEngine.kt:14, 27`; `BubbleReads.kt:45-47`), tuned on Hayai's softmax mean probability on JMangaBench_Read (ADR-0024). | **Must be re-calibrated per OCR engine in the spike.** CTC mean token probabilities behave differently from Seq2Seq softmax probabilities (the fork guessed 0.70 on synthetic data only). Even under Path A, check whether Hayai's confidence distribution shifts on Korean/Chinese crops. |
| Line joining (Path B only) | Hayai emits a single string with native spaces for Korean and no spaces for Japanese/Chinese. | If Path B splits bubbles into lines and runs a CTC recognizer per line: **Chinese lines join with `""` (no space)** (or ideographic space only if desired; `docs/research/2d-text-structure.md` showed `""` and `　` are safe), whereas **Korean lines MUST join with `" "` (ASCII space)** because Korean is space-delimited by *eojeol* (word phrases) and concatenating wrapped lines merges adjacent words into unparseable strings. |

### 3. Reading order and layout (`ContextAssembler`, `PaperMask`)

Verified in `pipeline/src/main/java/com/yomu/pipeline/context/ContextAssembler.kt` and `PaperMask.kt`:

- **Hardcoded right-to-left order (`ContextAssembler.kt:77-93`):**
  - `panelsInReadingOrder` splits horizontal tiers top-to-bottom (`:68-75`), then splits vertical columns and iterates **`columns.asReversed()`** (right-to-left, `:81`).
  - `inPanelOrder` groups bubbles into horizontal rows top-to-bottom, then sorts each row **`sortedByDescending { it.boundingBox.centerX() }`** (right-to-left, `:91-92`).
- **What Korean and Chinese actually need:**
  - **Korean manhwa / webtoons:** Strictly **left-to-right, top-to-bottom (L→R)** — both across side-by-side panels and within panels. Vertical-scroll webtoons mostly stack single-column panels top-to-bottom, where tier order dominates, and side-by-side bubbles read L→R.
  - **Chinese manhua:** **Split convention!** Mainland Chinese webtoons / digital manhua (Simplified Chinese) are predominantly **L→R horizontal**. Taiwanese and Hong Kong print-style manhua (Traditional Chinese, e.g., Tong Li / Jade Dynasty format) are frequently **R→L vertical**, identical to Japanese manga, while Taiwan webtoons are L→R.
  - **Design implication:** `ContextAssembler.assemble()` needs a `ReadingDirection` parameter (`RIGHT_TO_LEFT`, `LEFT_TO_RIGHT`) — a ~6-line change (`if (direction == RIGHT_TO_LEFT) columns.asReversed() else columns`, and `sortedBy` vs `sortedByDescending`). Default: `RIGHT_TO_LEFT` for Japanese, `LEFT_TO_RIGHT` for Korean and Chinese, with an optional per-reading-session or Settings override (or R→L vs L→R toggle) for Traditional Chinese print manhua.
- **Dark-gutter webtoons (`PaperMask.kt:9, 32-43`):**
  - `PaperMask` marks a pixel as paper iff `luminance >= 200` (`:9, 22`). Many Korean webtoons (action/fantasy/horror) use **black or dark-grey gutters** between panels. On a black-gutter page, `PaperMask.pageBounds()` returns empty, `readingArea()` falls back to the union of bubble boxes (`ContextAssembler.kt:54-63`), no gutters split, and all bubbles fall into one panel sorted by `inPanelOrder` (row-by-row top-to-bottom, L→R). For single-column vertical webtoons, row-by-row top-to-bottom is actually **already the right order** — the only loss is `---` panel separators in the prompt. Not a blocker for v1; log as a known limitation.

### 4. Translation prompts, output filters, grammar, LLM catalog, and `yomu-private`

#### 4a. Hardcoded `"Japanese"` in translation prompts & guards (`yomu-manga-translation-app`)

Every location where `"Japanese"` or Japanese-only logic enters translation:

1. **`TranslatablePage` (`core/src/main/java/com/yomu/core/TranslationSlot.kt:14-17`):** Carries `panels` and `targetLanguage`, **no `sourceLanguage`**.
2. **Batch page prompt (`ml/src/main/java/com/yomu/ml/IdKeyedPage.kt:17-26`):** Used by **both** `LlamaTranslationBridge` and `NetworkTranslationSlot`:
   - Line 19: `"Translate each Japanese line to ${page.targetLanguage.promptName}. Keep the [id] tag before each line. Panels are separated by ---."`
   - Must substitute `${page.sourceLanguage.promptName}` (`"Japanese"`, `"Korean"`, `"Chinese"` — keeping `"Japanese"` byte-identical for Japanese pages so ADR-0013/0015 baselines never drift).
3. **Per-line prompts (`ml/src/main/java/com/yomu/ml/LlamaTranslationBridge.kt:205-220`):**
   - `modelCardPrompt` (`:206-207`): `"Translate the following Japanese text into English.\n\n$target"` — CAT-Translate only; CAT must be blocked when source ≠ Japanese, keeping this prompt byte-identical for JA.
   - `translationOnlyPrompt` (`:209-214`): `"Translate the target Japanese manga text into natural ${language.promptName}..."` — substitute source language (and optionally `"comic"` / `"text"` or keep `"manga text"` for JA, `"manhwa text"`/`"Korean text"` for KO, `"manhua text"`/`"Chinese text"` for ZH — test in spike; `"Korean text"` / `"Chinese text"` avoids confusing small models with loanwords like "manhua").
   - `hyMt2Prompt` (`:217-219`): `"Translate the following text into ${language.promptName}..."` — **already source-agnostic!** Matches Tencent's official English prompt template verbatim (see [§B.3](#3-llm-catalog-compatibility-for-korean-and-chinese)).
4. **Ministral system message (`app/src/main/java/com/yomu/app/translation/LlmModelCatalog.kt:143-144`):**
   - `private const val MINISTRAL_SYSTEM_MESSAGE = "You are a manga translator. You translate Japanese into natural English."`
   - Note: This static string currently hardcodes **both** `"Japanese"` and `"English"` (already slightly stale for non-English targets!). For multi-source support, `ModelProfile.systemMessage` (or `LlamaTranslationBridge`) should render a dynamic system message for Ministral (e.g., `"You are a comic translator. You translate ${page.sourceLanguage.promptName} into natural ${page.targetLanguage.promptName}."`, keeping the exact current wording when JA→EN if desired).
5. **Non-translation & residue guards (`pipeline/src/main/java/com/yomu/pipeline/translation/TranslationEngine.kt:14-63`):**
   - `NON_TRANSLATION_PATTERNS` (`:16, 20, 21`): Regexes explicitly match `japanese` (`translate these japanese`, `japanese text`). Widen to `(?:japanese|korean|chinese)` so refusals like `"I cannot translate the given Korean text"` are still caught.
   - `deadTranslationReason(text)` (`:44-49`): Calls `text.hasJapaneseScript()` (`:47`), which checks `CJK` (`:38`) only. Must become `deadTranslationReason(text, sourceLanguage)` checking **Hangul** for Korean and **Hanzi** for Chinese (and Kana/Kanji for Japanese) — otherwise untranslated Korean echoes pass straight to the overlay!
6. **Batch reply grammar line-length cap (`ml/src/main/java/com/yomu/ml/BatchReplyGrammar.kt:10-23, 55-56`):**
   - `lineLimit(source) = maxOf(160, ceil(2 * 3.1 * source.length).toInt()).coerceAtMost(2000)` where `TRANSLATION_GROWTH = 3.1` was derived from Japanese→English (`2.39×`) × English→French (`1.29×`) (#451).
   - **Expansion ratio check for KO and ZH:**
     - **Chinese (Hanzi)** is **denser** per character than Japanese (Japanese mixes syllabic kana with kanji, whereas Mandarin is pure logographic Hanzi with no spaces). Empirical ZH→EN character ratios run ~3.0–3.5× (vs. ~2.4× for JA→EN), so ZH→FR/RU can reach ~4.0–4.5×. Because `lineLimit` already multiplies by `2×` safety factor (`2 × 3.1 = 6.2` chars per source char, floor 160), a 30-char Chinese bubble gets a cap of 186 chars (sufficient for ~120–135 chars of French). For a 60-char Chinese narration box (~240–270 chars in French), `6.2 × 60 = 372` chars still gives ~1.4× headroom, though bumping `TRANSLATION_GROWTH` for Chinese to `~4.0` (yielding `8.0×` cap) is safer and cheap.
     - **Korean (Hangul)** uses **spaces** and syllabic blocks, so KO→EN character ratio is *lower* than JA→EN (~1.8–2.2×). The existing `3.1` factor (`6.2×` cap, floor 160) has abundant headroom for Korean.
   - **Source truncation (`TranslationEngine.kt:121`):** `MAX_SOURCE_CHARS = 300` is fine for all three (300 Hanzi is already a long wall of text).
   - **Target language / source language collision:** None today — Yomu's 6 target languages (`en, pt-BR, es, fr, de, ru`, `TargetLanguage.kt:7-13`) do not overlap with `{ja, ko, zh}`. If Korean or Chinese is ever added as a *target* language later, same-language pairs would need to be disallowed.

#### 4b. `yomu-private` Cloud translator audit (`4bb449e`)

The private Cloud translator (`cloud/` Android module + `server/` Ktor backend) is directly affected and requires coordinated, backward-compatible updates:

| File (`yomu-private`) | Finding | Required change |
|---|---|---|
| `cloud/src/main/java/com/yomu/cloud/CloudTranslationSlot.kt:158-173` | `requestBody()` sends `bubbles`, `targetLanguage`, `purchaseToken`, `appVersion`, optional `suggestNames` — **no `sourceLanguage`**. | Add `addProperty("sourceLanguage", page.sourceLanguage.code)` (or omit when `"ja"` for wire parity with older servers until deployed). |
| `server/src/main/kotlin/com/yomu/cloud/server/PageRequest.kt:30-45` | `readPageRequest()` parses `targetLanguage` only; rejects unknown/missing required fields. | Parse **optional** `sourceLanguage` (`ja` / `ko` / `zh`), **defaulting to `SourceLanguage.JAPANESE`** when absent so already-shipped APKs keep working without a forced upgrade. |
| `server/src/main/kotlin/com/yomu/cloud/server/TranslationProvider.kt:32, 71-88` | `ProviderPage` has no source language. `pagePrompt()` hardcodes `"Translate each Japanese line to ${page.language.promptName}."` (`:73`) and `NAMES_INSTRUCTION` hardcodes `"each name as the Japanese writes it"` (`:87`). | Add `sourceLanguage` to `ProviderPage`; interpolate `${page.sourceLanguage.promptName}` in both `pagePrompt()` and `NAMES_INSTRUCTION`. Keep `"Japanese"` byte-identical for `ja`. |
| `server/src/main/kotlin/com/yomu/cloud/server/ReplyCleanup.kt:40-62` | `suggestedNames()` checks `name.term.length <= 30` and `lines.any { name.term in it }` (`:58`). | Substring check works for Korean/Chinese stems too! Note: for Korean, if Claude/OpenRouter suggests an inflected form (`철수가`) instead of the stem (`철수`), the reader gets a particle-bound suggestion unless `NAMES_INSTRUCTION` asks for base names without Korean particles. |
| `server/.../ClaudeProvider.kt`, `OpenRouterProvider.kt`, `TranslateRoute.kt`, `Sync.kt` | Claude Haiku 5.5 (`ClaudeProvider.kt:64`) and OpenRouter fallback (`OpenRouterProvider.kt:67`) use structured JSON schemas and `pagePrompt(page)`. `TranslateRoute.kt` logs counts/tokens only (no language assumptions). `Sync.kt` syncs glossary `{term, rendering}` keyed by `term` (`:21`), script-agnostic. | No schema or billing/quota changes needed; optionally log `source=${request.page.sourceLanguage.code}` in `TranslateRoute.kt:53` for ops visibility. Verify Haiku 5.5 / fallback quality on KO & ZH in a quick server check. |

### 5. Name glossary, Page Recall, Recent (Room DB), Page Report, and Typesetter

| Area | Current behaviour (`file:line`) | Impact for Korean / Chinese |
|---|---|---|
| **Name glossary** | `NameGlossary.kt:14-22` does exact substring replacement, longest term first, in one pass, with no word boundaries or normalization. Synced as flat `{term, rendering}` (`yomu-private/server/.../Sync.kt:21`). | **Korean (agglutinative particles):** Exact substring matching is actually an *advantage* here! Because Korean attaches particles directly to nouns (`철수가`, `철수를`, `철수에게`, `철수의`), replacing `"철수"` → `"Cheolsu"` yields `"Cheolsu가"`, `"Cheolsu를"`, which LLMs understand cleanly — **provided** the reader enters the bare stem `"철수"` (not `"철수가"`). Watch out for short 1–2 syllable Hangul names colliding inside common words (exact same trade-off Japanese already has with short kana names). **Chinese (Simplified vs. Traditional):** No automatic S↔T conversion; an entry written in Simplified (`张伟`) will not match Traditional (`張偉`) unless entered separately. Document in glossary UX; do not add a heavyweight OpenCC dependency in v1. |
| **Page Recall** | `PageRecall.kt:16-30` (`PageSettings`) holds `translator`, `serverModel`, `translationModel`, `detectionModel`, `ocrModel`, `generation`, `runtime`, `detectionThreshold`, `fontScale`, `targetLanguage`, `glossary` — **no `sourceLanguage`**. | **Must add `sourceLanguage: SourceLanguage`** to `PageSettings` (and snapshot it in `OverlayService.kt:1065-1080`)! Even under Path A where `ocrModel` stays `hayai_ocr_v2.7` across all languages, switching source language changes reading order, script filter, and translation prompt, so failing to key on `sourceLanguage` would falsely recall a page translated under the wrong source language. |
| **Room DB & Recent** | `TranslationEntity.kt:13` **already has `val sourceLanguage: String`** — **zero Room migration needed!** However, `OverlayService.kt:1091` hardcodes `sourceLanguage = Constants.DEFAULT_SOURCE_LANGUAGE` (`"ja"`), and `SessionManager.kt:67` checks `it.targetLanguage == targetLanguage` without checking `sourceLanguage`. `RecentText.kt:48-53` (`recentDetail`) displays only `targetLanguage`. | Wire real `sourceLanguage.code` (`"ja"`, `"ko"`, `"zh"`) into `TranslationResult` and `OverlayService.savePage()`; check `it.sourceLanguage == sourceLanguage` in `SessionManager.kt:67`; optionally show `"Korean → English"` in `recentDetail` when `sourceLanguage != "ja"`. Rename internal helper `japanese(saved)` in `RecentText.kt:42`. |
| **Page Report** | `PageReport.kt:19-36, 71` serializes `settings: PageSettings` into `page.json`. | Adding `sourceLanguage` to `PageSettings` automatically includes it in `page.json`! Update KDoc on `ocrDropped` (`:28`). |
| **Typesetter** | `Typesetter.kt:24, 190-197` (`CJK_START = 0x3000`): treats any word containing a char `>= 0x3000` as breakable anywhere so untranslated source fallback text doesn't widen the box. | Both Hanzi (`U+4E00+`) and Hangul (`U+AC00+`) are `>= 0x3000`, so fallback wrapping already handles them cleanly! (And translated output in Yomu's 6 target languages is unaffected.) |

### 6. UI / UX, Settings, and state management

#### Single source of truth (avoiding the #446 fork's traps)

Issue #434's review of fork #446 flagged two concrete design traps to avoid:
1. **No dual source of truth:** Never store an independent "OCR model" slot preference alongside a separate "Source language" preference that can drift out of sync.
   - **Path A (single multilingual Hayai OCR):** `SourceLanguageStore` (`PREF_SOURCE_LANGUAGE`, default `"ja"`) is the single source of truth; the OCR slot remains `hayai_ocr_v2.7`.
   - **Path B (per-language OCR models):** `SourceLanguageStore` is the single source of truth, and the OCR model ID is **derived** from `SourceLanguage` (each `SourceLanguage` maps to its curated OCR deliverable ID, or `ModelSlotSelection` binds `ModelType.OCR` per source language rather than letting the reader pick mismatched source + OCR).
2. **No `"Auto"` source language:** Defaulting to `"Auto"` dropped `"Japanese"` from every prompt (breaking CAT-Translate's model-card prompt and weakening small-LLM prompts). Source language must always be an explicit choice (`Japanese`, `Korean`, `Chinese`), defaulting to `Japanese` on upgrade and fresh install so existing users see zero regression.
3. **One `CHINESE` source vs. separate `SIMPLIFIED` / `TRADITIONAL`:**
   - **Recommended: One `Chinese` source language** (`code = "zh"`, `promptName = "Chinese"`), because both Hayai v2.7 and `PP-OCRv5_mobile_rec` / `PP-OCRv6_small_rec` read **both** Simplified and Traditional Chinese in a single model, and LLMs translate both under `"Chinese"`.
   - The one real difference between mainland manhua (Simplified) and TW/HK print manhua (Traditional) is **reading order (L→R vs. R→L)**. Exposing a clean reading-direction setting (defaulting to L→R for KO/ZH and R→L for JA, with an override when reading R→L Traditional manhua) solves this without forcing readers to guess whether a scan is Simplified or Traditional just to pick a language — and keeps the language list to 3 clean entries (`Japanese`, `Korean`, `Chinese`).

#### Inventory of UI files that hardcode `"Japanese"` (all verified on disk)

| Surface | File & line | Current hardcoded string | Required update |
|---|---|---|---|
| Home & Settings language label | `app/.../ui/settings/LanguageSheet.kt:9` | `"Japanese → ${language.promptName}"` | `"${source.promptName} → ${target.promptName}"` |
| Home quick controls | `app/.../ui/home/ReadingChoices.kt:53, 59` | Single `Language` row opening target-only `LanguageSheet` | Update `LanguageSheet` (or two-part sheet: "Read from" + "Translate into", or two rows) so reader can switch source & target from Home and Settings. |
| Overlay reading panel | `app/.../overlay/OverlayLanguageSwitch.kt:76` | `"Japanese → ${targetLanguage().promptName}"` | Show `"${source.promptName} → ${target.promptName}"` and let reader switch source language from the reading panel (if Path B and OCR pack isn't downloaded yet, prompt/open app or start download cleanly). |
| Setup stepper (#547) | `app/.../ui/home/SetupScreen.kt:140`, `SetupKitStep.kt:33`, `SetupProgress.kt:47`, `ReadingHero.kt:133, 135` | `"Yomu reads Japanese. Pick the language you read in."`, `"Japanese reader"`, `"reads the Japanese"` | Let reader choose source language in Step 1 (defaulting to Japanese) or generalize copy to `"Text reader"` / `"reads the text"`. Under Path B, Step 2 downloads the OCR pack matching Step 1's source language. |
| Settings › Translator & Advanced | `app/.../ui/settings/TranslatorSettings.kt:52`, `AdvancedSettings.kt:37` | `"What turns the Japanese into ..."`, `"Reads the Japanese inside each bubble."` | Interpolate source language name (or `"the text"`). |
| Name glossary UI | `app/.../ui/settings/NameGlossarySettings.kt:80`, `app/.../overlay/BubbleNameFields.kt:55` | `label = { Text("Japanese") }` / `cardLabel(context, "Japanese")` | Use current source language name (or `"Original"` / `"Source text"` since one glossary spans all sources). |
| Overlay bubble card (#553) | `app/.../overlay/BubbleCard.kt:86, 89` | `cardLabel(context, "Japanese")`, `textRow("Japanese", ...)` | Pass page's `SourceLanguage` into `TranslationRenderOverlay.show()` → `bubbleCard()` so the card header and clipboard label say `"Korean"` / `"Chinese"` / `"Japanese"`. |
| Overlay progress capsule | `app/.../overlay/TranslationStatusOverlay.kt:94` | `"Reading Japanese text"` | `"Reading ${source.promptName} text"` or `"Reading text"`. |
| Language-switch offer (#338) | `app/.../service/ModelSlotSelection.kt:153-186, 261-276`, `LanguageSwitch.kt:14` | Only checks `multilingual` for non-English *target* languages. | Extend offer/block logic to check **source language compatibility** too: if the reader is on `CAT-Translate 0.8B/1.4B` and switches source to Korean or Chinese, offer switching to `LlmModelCatalog.recommended(...)` (same `LanguageSwitch.Offer` UX!). |

### 7. Docs and ADRs impacted

- **`CONTEXT.md:1, 3, 80, 114`:** Line 114 explicitly defines *"The source is always Japanese"*; line 80 defines Glossary entry as *"A Japanese term"*; line 3 says *"Manga translation"*. Must be updated when the new ADR is accepted.
- **`AGENTS.md:97`:** Scope line currently says *"Japanese → English, Brazilian Portuguese, Spanish, French, German and Russian"*.
- **`README.md`:** Public description of supported languages.
- **New ADR required (per #434 AC #3):** `docs/adr/0027-source-languages-korean-and-chinese.md` (numbering subject to next available ADR), recording:
  1. Scope expansion to Japanese, Korean, and Mandarin Chinese (Simplified & Traditional);
  2. OCR decision (Path A: Hayai v2.7 single reader, vs. Path B: Hayai + PP-OCRv5/v6 CTC + tiny line detector);
  3. Explicit `SourceLanguage` (no `"Auto"`), single source of truth;
  4. Reading direction default (L→R for KO/ZH, R→L for JA) and override policy;
  5. LLM source-language compatibility rule (extending `CONTEXT.md`'s maker-doc `Language label` rule to source languages, gating CAT-Translate to Japanese).
- **ADRs amended in part:** ADR-0024 (if Path B adds secondary OCR readers), ADR-0026 (recommended model must satisfy *both* source and target language — already true for both current rungs, needs explicit rule for future rungs).

---

## Part B: External primary-source technical research

### 1. Detector: `ogkalu/comic-text-and-bubble-detector` (RT-DETR v4-s)

- **Primary source:** [`ogkalu/comic-text-and-bubble-detector`](https://huggingface.co/ogkalu/comic-text-and-bubble-detector) (pinned at `16e8a62`, `detector-v4-s_int8.onnx`, 11,120,765 bytes, Apache-2.0; RT-DETR-v2 ResNet-50-vd backbone).
- **Language & format coverage:** The model card states it was trained on **~11,000 images covering Japanese Manga, Korean Webtoons, Chinese Manhua, and Western Comics**. Unlike manga-only YOLO models trained strictly on Manga109, its training data explicitly includes vertical webtoons (sliced/resized vertically during training) and color manhua.
- **Classes:** `bubble`, `text_bubble`, `text_free`.
- **Known limitations / gaps to verify in Phase 0:**
  - The training dataset is not published and no per-language (manga vs. webtoon vs. manhua) recall breakdown is published on the model card.
  - Yomu enforces a `0.50f` floor on `text_free` (`OnnxRuntime.kt:229`) tuned on Japanese OpenMantra + Google Photos toolbar. Webtoons frequently place floating commentary, narrator boxes, and internal monologue directly over painted art (`text_free`), so the spike must measure `text_free` recall at `0.50` vs. `0.35` on real webtoon/manhua screenshots.
  - `ogkalu2/comic-translate` uses this same detector family across manga, webtoons, and manhua in production.

### 2. OCR candidates for Korean and Mandarin Chinese

Yomu's hard constraints (ADR-0014, ADR-0017, ADR-0019, ADR-0024):
- **Permissive FOSS weights & runtime:** Apache-2.0 or MIT only; **no proprietary Play Services binary blobs** (must work on de-Googled / Obtainium installs and comply with AGPL-3.0 distribution).
- **On-device CPU via ONNX Runtime Android** (`onnxruntime-android:1.32.0`, `ml/build.gradle.kts:43`), reasonable download footprint, mobile CPU latency.
- **Full script coverage:** Korean Hangul (modern syllables + word spacing), Simplified Chinese, Traditional Chinese, horizontal **and** vertical text (for Traditional Chinese print manhua).

#### Candidate comparison matrix

| Candidate | Primary source | Licence | Korean | ZH-Hans | ZH-Hant | Vertical text | Line splitter needed? | ONNX size | Verdict for Yomu |
|---|---|---|---|---|---|---|---|---|---|
| **Hayai OCR v2.7 Supernova** *(already shipped)* | [`JustANormalTinkerer/hayai-ocr-v2.7-supernova`](https://huggingface.co/JustANormalTinkerer/hayai-ocr-v2.7-supernova), [`artsaraiva/hayai-ocr-v2.7-onnx`](https://huggingface.co/artsaraiva/hayai-ocr-v2.7-onnx) | **Apache-2.0** | Yes (card; 6,271 Hangul tokens in shipped vocab, 4,027 space-prefixed) | Claimed on card; **only 31/77 strict-Simp probe chars are single BPE tokens** (byte fallback exists) | Yes (card; 69/77 strict-Trad probe chars are single tokens) | **Yes** (native 2D RoPE + NaFlex patches) | **No** (single-pass multi-line crop) | **0 MB extra** (199 MB already installed) | **Test #1 in spike!** Potential zero-model win; Simplified Chinese & real webtoon accuracy unverified. |
| **PP-OCRv5 mobile** (`PP-OCRv5_mobile_rec` + `korean_PP-OCRv5_mobile_rec`) | [`PaddlePaddle/PP-OCRv5_mobile_rec_onnx`](https://huggingface.co/PaddlePaddle/PP-OCRv5_mobile_rec_onnx), [`PaddlePaddle/korean_PP-OCRv5_mobile_rec`](https://huggingface.co/PaddlePaddle/korean_PP-OCRv5_mobile_rec), [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) | **Apache-2.0** | **Yes** (`korean_PP-OCRv5_mobile_rec`, KO+EN+digits) | **Yes** (`PP-OCRv5_mobile_rec`, 18,383-char dict) | **Yes** (same `PP-OCRv5_mobile_rec` model) | Trained on vertical crops; standard pipeline rotates tall lines (`H/W > 1.5`) 90° | **Yes** (expects single line `[1, 3, 48, W]`) | ~16.5 MB (ZH) + ~13.5 MB (KO) (+ ~1.8–4.8 MB det) | **Primary Path B candidate.** Proven mobile speed, tiny download, Apache-2.0, full KO + ZH-Hans + ZH-Hant coverage. |
| **PP-OCRv6 small / tiny** (`PP-OCRv6_small_rec_onnx`, `PP-OCRv6_tiny_det_onnx`) | [`PaddlePaddle/PP-OCRv6_small_rec_onnx`](https://huggingface.co/PaddlePaddle/PP-OCRv6_small_rec_onnx), [`PaddlePaddle/PP-OCRv6_tiny_det_onnx`](https://huggingface.co/PaddlePaddle/PP-OCRv6_tiny_det_onnx) | **Apache-2.0** | **No official Hangul** (50-lang set covers ZH/JA/EN/Latin; community KO fine-tunes exist) | **Yes** (core language, 81.3% avg acc) | **Yes** | Needs line det + rotation for vertical columns | **Yes** (`[N, 3, 48, W]`) | ~20.2 MB (`small_rec`), ~4.5 MB (`tiny_rec`), **~1.8 MB (`tiny_det`)**, ~9.9 MB (`small_det`) | **Strong Path B upgrade for ZH rec + universal 1.8 MB line detector.** Not an official solution for KO yet. |
| **Baberu OCR v1.2** | [`genshiai-daichi/baberu-ocr`](https://huggingface.co/genshiai-daichi/baberu-ocr) | **Apache-2.0** | **No** (JA/ZH/EN only) | Yes | Yes | Yes | No | 122 MB ONNX | **Skip.** Already rejected in ADR-0024 (7× slower than manga-ocr on CPU) and lacks Korean. |
| **`manga-image-translator` `48px_ctc` / `ocr_48px`** | [`zyddnys/manga-image-translator`](https://github.com/zyddnys/manga-image-translator) | Repo **GPL-3.0**; weights MIT-style / citation grant (ambiguous provenance) | Yes | Yes | Yes | Yes (vertical + horizontal) | **Yes** (`[N, 3, 48, W]`) | **~157 MB ONNX** (ResNet + Transformer + CTC) | **Skip.** 10× heavier than PP-OCRv5/v6 mobile, unclear weight licence chain vs. ADR-0017's strict Apache-2.0/MIT rule, and still needs a line detector. |
| **EasyOCR** (`JaidedAI/EasyOCR`) | [`JaidedAI/EasyOCR`](https://github.com/JaidedAI/EasyOCR) | Apache-2.0 | Yes (`ko`) | Yes (`ch_sim`) | Yes (`ch_tra`, separate model) | Poor (horizontal CRAFT + CRNN) | Yes (CRAFT) | Heavy PyTorch models, no official mobile ONNX | **Skip.** Older CRNN accuracy lags PP-OCRv5/v6; splits S/T Chinese into separate models. |
| **Pororo** (`kakaobrain/pororo`) | [`kakaobrain/pororo`](https://github.com/kakaobrain/pororo) | Apache-2.0 | Yes (used by `comic-translate` for KO) | No (not a ZH comic OCR) | No | Horizontal | Yes (CRAFT) | Heavy desktop Python/PyTorch stack (archived/unmaintained) | **Skip.** Desktop Python NLP toolkit, not a maintained mobile ONNX engine. |
| **PARSeq** (`baudm/parseq`) | [`baudm/parseq`](https://github.com/baudm/parseq) | Apache-2.0 (mixed NOTICE) | Not pretrained (Latin only) | Not pretrained | Not pretrained | No | Yes | — | **Skip.** No official KO/ZH pretrained weights. |
| **Surya** (`VikParuchuri/surya`) | [`datalab-to/surya`](https://github.com/datalab-to/surya) | Code Apache-2.0; **weights modified Open RAIL-M (revenue cap)** | Yes | Yes | Yes | Yes | Built-in | Desktop-class (hundreds of MB) | **Skip (licence + size).** Violates ADR-0017 Apache-2.0/MIT rule. |
| **Google ML Kit Text Recognition v2** | [ML Kit Docs](https://developers.google.com/ml-kit/vision/text-recognition/v2/android), [ML Kit Terms](https://developers.google.com/ml-kit/terms) | **Proprietary Google Play Services / ML Kit ToS** | Yes (`ko`) | Yes (`zh`) | Yes (`zh`) | Limited | Built-in | Play Services binary | **Hard reject.** Incompatible with AGPL-3.0 / Obtainium FOSS distribution, no-reverse-engineering / telemetry ToS, and ADR-0019. |

#### Deep dive: Hayai OCR v2.7 tokenizer evidence (verified on disk)

Inspecting `scripts/speed-fixtures/models/vision/hayai_tokenizer.json` (16,000 BPE entries, `artsaraiva/hayai-ocr-v2.7-onnx@faa0433`, exported from `JustANormalTinkerer/hayai-ocr-v2.7-supernova@5289b2c` per ADR-0024):

| Script bucket in shipped `hayai_tokenizer.json` | Token count | Share of 16,000 vocab | Notes |
|---|---:|---:|---|
| Hangul syllables (`U+AC00–U+D7A3`) | **6,271** | **39.2%** | Covers 1,481 unique Hangul syllables; **4,027 tokens are space-prefixed** (`' 그'`, `' 있'`), confirming native Korean word-spacing training. |
| CJK Unified Ideographs (`U+4E00–U+9FFF`) | **4,963** | **31.0%** | Covers 3,743 unique ideographs. Probe of 77 strict Traditional-only vs. 77 strict Simplified-only common chars: **69/77 Traditional** present as single/merged tokens vs. **31/77 Simplified** (missing high-frequency Simplified chars like `这, 们, 没, 说, 对, 么, 个, 还, 给, 见, 问` — decodable via 2–3 byte BPE tokens, which may slow decode or hurt accuracy). |
| Hiragana | 1,948 | 12.2% | — |
| Katakana | 683 | 4.3% | — |
| ASCII / Latin words | 992 | 6.2% | — |
| Partial UTF-8 byte tokens & other | 1,143 | 7.1% | Guarantees zero `<unk>` for any Unicode script. |

**Important caveat:** ADR-0024 notes that `artsaraiva/hayai-ocr-v2.7-onnx` was exported from checkpoint `5289b2c`, and *"later revisions carry a newer fine-tune"* (including WiSE-FT merges on `JustANormalTinkerer/hayai-synth-multilingual`). The Phase 0 spike should test the **already-pinned `faa0433` ONNX** first, and if Simplified Chinese or Korean misses, also check whether a newer `hayai-ocr-v2.7-supernova` revision improved KO/ZH before committing to Path B.

#### Deep dive: Line splitting inside detected bubbles (Path B only)

If Path B is needed (PP-OCRv5 or PP-OCRv6 CTC line recognizers, which expect single horizontal lines `[1, 3, 48, W]`), bubbles detected by RT-DETR are **multi-line crops** and must be split into single lines before CTC decoding.

| Approach | Extra download | Color webtoons & dark/textured bubbles | Tilted / curved text | Vertical Traditional Chinese columns | Verdict |
|---|---|---|---|---|---|
| **Heuristic ink-row projection** (approach used in fork #446) | 0 MB | **Fails badly.** Dark/colored/gradient backgrounds and floating `text_free` over art have no clean white horizontal valleys; outlined strokes on colored art merge rows into one tall band. | Fails (tilted rows overlap vertically). | **Fails** unless a separate vertical-column projection branch + aspect heuristic is built (and `2d-text-structure.md` §2a already showed projection profiles had only 37% precision on narrow columns). | **Do not use as sole splitter.** Only viable on clean white monochrome bubbles. |
| **`PP-OCRv6_tiny_det_onnx`** (PaddlePaddle, Apache-2.0) | **~1.8 MB** (0.43M params, LCNetV4 + RepLKFPN) | **Designed for scene/color text.** Outputs rotated polygons (`minAreaRect`) per text line over arbitrary backgrounds. | Handles rotated/curved lines. | Outputs vertical line boxes (`height > width`); crops with `H/W > 1.5` rotate 90° CCW before `[1, 3, 48, W]` rec, and columns sort R→L. | **Recommended if Path B is chosen.** Tiny 1.8 MB cost; also directly reusable for #438 ruby/column work noted in `tech-scan-2026-11.md` Part C §4. |
| **`PP-OCRv5_mobile_det_onnx`** (PaddlePaddle, Apache-2.0) | ~4.8 MB | Strong on scene/color text; widely deployed in RapidOCR. | Handles rotated/curved lines. | Same polygon + 90° rotation flow. | Strong fallback if `PP-OCRv6_tiny_det` misses small comic lines in the spike (or step up to `PP-OCRv6_small_det_onnx`, ~9.9 MB). |
| **`comic-text-detector`** (`dmMaze`, GPL-3.0) | ~95 MB ONNX | Good on manga/comics. | Good. | Good. | **Skip.** 50× larger than `PP-OCRv6_tiny_det` and redundant with RT-DETR v4-s. |

Note on **PP-OCRv6 ONNX decoder head:** PP-OCRv6 uses multi-head training (CTC + NRTR), where inference/ONNX export uses the fast single-pass CTC branch (`[1, 3, 48, W]` → `[1, T, V]` logits, greedy CTC collapse + blank removal). Verify the exact ONNX input/output tensor names (`x` / `fetch_name_0` or `softmax`) and `inference.yml` character list during the Phase 0 spike.

#### Comparable open-source projects (verified from primary repos)

- **`ogkalu2/comic-translate`:** RT-DETR detector → `manga-ocr` (JA), `Pororo` (KO), `PP-OCRv5` (ZH & everything else).
- **`koharu-rs/koharu`:** Local Rust ONNX pipeline; adopted `Hayai OCR` as default for manga (`tech-scan-2026-11.md` Part C), with multilingual CJK+EN OCR support.
- **`FumetoReaderPlus` (Android, GPL-3.0):** Runs `PP-OCRv6` line detector + CTC recognizer on ONNX Runtime Android (XNNPACK CPU) — confirms PP-OCRv6 ONNX graphs run on Android CPU.

---

### 3. LLM catalog compatibility for Korean and Chinese

Applying `CONTEXT.md`'s strict **`Language label` rule** (*"documentation from the model's maker — its card, release notes, technical report or the maker's published language list — names the language; a count alone never counts, and readers' impressions never count"*):

| Model family in `LlmModelCatalog.kt` | Deliverables (count) | Maker-documented Korean? | Maker-documented Chinese (Simp & Trad)? | Primary source | Source-language eligibility | Notes / prompt impact |
|---|---|---|---|---|---|---|
| **Qwen2.5 1.5B Instruct** *(default, Ladder Rung 2)* | 1 | **Yes** | **Yes** | [`Qwen/Qwen2.5-1.5B-Instruct`](https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct) ("Multilingual support: 29+ languages including Chinese, English, ..., Japanese, Korean") | **JA, KO, ZH** | Default & ladder rung 2 work for all three sources out of the box. |
| **Qwen3.5** *(0.8B = Ladder Rung 1; 2B/4B/9B + Uncensored)* | 7 | **Yes** | **Yes** (Simplified & Traditional) | [`qwen.ai/blog?id=qwen3.5`](https://qwen.ai/blog?id=qwen3.5) ("Multilingual Support", 201 languages list explicitly names Simplified Chinese, Traditional Chinese, Korean) | **JA, KO, ZH** | Floor rung (`0.8B`, per-line) works for all three sources. Abliterated copies inherit base's label (`LlmModelCatalog.kt:42`). |
| **Qwen3 4B Instruct 2507** | 1 | **Yes** | **Yes** (Simplified & Traditional) | Qwen3 Technical Report ([arXiv:2505.09388](https://arxiv.org/abs/2505.09388), Table 10, 119 languages explicitly names Chinese & Korean) | **JA, KO, ZH** | Batch prompt works as-is once `"Japanese"` is parameterized. |
| **Ministral 3 Instruct 2512** *(3B, 8B)* | 2 | **Yes** | **Yes** | [`docs.mistral.ai/resources/languages`](https://docs.mistral.ai/resources/languages) ("Language models — East Asian: Chinese, Japanese, Korean") | **JA, KO, ZH** | **`MINISTRAL_SYSTEM_MESSAGE` (`LlmModelCatalog.kt:143-144`) MUST be parameterized** — currently hardcodes `"Japanese"` and `"English"`. |
| **Hy-MT2 1.8B** | 1 | **Yes** (`ko` / 韩语) | **Yes** (`zh` / 中文, incl. Traditional) | [`tencent/Hy-MT2-1.8B`](https://huggingface.co/tencent/Hy-MT2-1.8B) ("Supported Languages": 33 languages + 5 Chinese dialects) | **JA, KO, ZH** | `hyMt2Prompt` (`LlamaTranslationBridge.kt:217-219`) is **already source-agnostic** and matches the card's English template verbatim! Strong candidate for ZH/KO→EN/multilingual. |
| **Gemma 4** *(E2B, E4B + Uncensored)* | 4 | Unlisted by name on card ("140+ languages") | Unlisted by name on card ("140+ languages") | [`google/gemma-4-E2B-it`](https://huggingface.co/google/gemma-4-E2B-it) | **Policy decision** (strict rule = unverified; practically multilingual) | Currently marked `multilingual = false` (`LlmModelCatalog.kt:332, 348`) for the exact same reason (card cites count only, not named list). Decide in ADR whether `sourceLanguages` blocks Gemma 4 or allows it with an Experimental note (only CAT is truly single-source). |
| **Ternary-Bonsai** *(4B, 8B)* | 2 | Unlisted on PrismML card (inherits Qwen3-4B/8B vocab) | Unlisted on PrismML card | [`prism-ml/Ternary-Bonsai-4B-gguf`](https://huggingface.co/prism-ml/Ternary-Bonsai-4B-gguf) | **Policy decision** (same as Gemma 4; currently `multilingual = false`) | Experimental Q2_0; no maker language list. |
| **CAT-Translate** *(0.8B, 1.4B)* | 2 | **No** | **No** | [`cyberagent/CAT-Translate-0.8b`](https://huggingface.co/cyberagent/CAT-Translate-0.8b), CAT-Translate paper | **JA only** (English target only) | **Must be blocked when source ≠ Japanese.** `modelCardPrompt` (`:206-207`) is JA→EN only; selecting KO or ZH while on CAT must trigger `LanguageSwitch.Offer` to the recommended ladder model (ADR-0026). |
| **Network translator ("Your server") & Cloud (`yomu-private`)** | — | Model-dependent (Claude Haiku 5.5 supports KO & ZH) | Model-dependent (Claude Haiku 5.5 supports KO & ZH) | ADR-0023; `ClaudeProvider.kt:64` | **JA, KO, ZH** | Just like target languages (ADR-0023), phone-model restrictions never block server/cloud translators. |

**Key takeaway for the ladder (ADR-0026):** Both rungs currently on `LlmModelCatalog.LADDER` (`Qwen3.5 0.8B` and `Qwen2.5 1.5B`, `LlmModelCatalog.kt:410`) natively support **all three source languages** AND **all six target languages**! No new LLM downloads or ladder rungs are required to ship Korean and Chinese.

---

## Part C: Concrete effort and implementation plan

Tailored to Yomu's workflow (`AGENTS.md`: one GitHub issue → one focused worktree/branch → TDD → PR with bare `Closes #NN`).

### Phase 0: Validation spike and ADR (closes #434)

**Effort:** **S** (1–2 days desktop work; 0 production code; publish spike tag `spike-434` per `AGENTS.md`).

1. **Test corpus (small, representative, real pages — not committed to repo):**
   - 5–8 **Korean webtoon / manhwa** phone-aspect screenshots (mix of white bubbles, colored/dark bubbles, unboxed narration/thoughts over art, dark gutters, slang/onomatopoeia).
   - 5–8 **Simplified Chinese manhua** screenshots (horizontal L→R webtoon/manhua, color backgrounds, dense exposition).
   - 4–5 **Traditional Chinese manhua** screenshots (vertical R→L print-style bubbles + horizontal webtoon bubbles).
2. **Spike check 1 — Detector recall (`rtdetr_v4s_int8.onnx`):**
   - Run Yomu's exact desktop replica of `OnnxRuntime.kt` (640×640 stretch, `text_bubble >= 0.25`, `text_free >= 0.50`, IoU 0.80 / containment 0.90 NMS) on all test pages.
   - Count by eye: total real speech/narration bubbles, recalled, merged, missed, and false-positive SFX/UI boxes. Also check `text_free` at `0.35` vs. `0.50` to see if webtoon narration needs a lower floor.
3. **Spike check 2 — OCR head-to-head (accuracy, confidence distribution, and CPU speed ratio):**
   - **Arm 1 (Path A):** Shipped `Hayai OCR v2.7` (`artsaraiva/hayai-ocr-v2.7-onnx@faa0433`, 192-patch cap) directly on the RT-DETR crops. Log CER/exact-by-eye, mean token confidence for right vs. wrong reads (verify 0.85 gate), token counts (check `MAX_LENGTH = 128` on long Simplified Chinese boxes), and ms/crop.
   - **Arm 2 (Path B — PP-OCRv5):** `PP-OCRv6_tiny_det_onnx` (1.8 MB) + `korean_PP-OCRv5_mobile_rec` (~13.5 MB) for KO, and `PP-OCRv5_mobile_rec_onnx` (~16.5 MB) for ZH-Hans & ZH-Hant (rotating crops with `H/W > 1.5` by 90° CCW, joining KO with `" "` and ZH with `""`). Also compare ink-row projection vs. `PP-OCRv6_tiny_det` on colored webtoon bubbles to confirm the failure mode.
   - **Arm 3 (Path B — PP-OCRv6 for ZH):** `PP-OCRv6_tiny_det_onnx` + `PP-OCRv6_small_rec_onnx` (~20.2 MB) on ZH-Hans & ZH-Hant.
   - *(Optional Arm 1b if Arm 1 fails on ZH-Hans or KO):* Check latest `JustANormalTinkerer/hayai-ocr-v2.7-supernova` commit vs. `5289b2c`.
4. **Spike check 3 — Sanity-check default LLM (`Qwen2.5 1.5B Q4_K_M`):**
   - Run 2 Korean and 2 Chinese pages through the desktop `llama.cpp` harness with parameterized `idKeyedPagePrompt` (`"Translate each Korean/Chinese line to English..."`) and `batchReplyGrammar` to verify no unexpected refusals, line-cap truncations, or script residue.
5. **Go / No-Go decision & ADR:**
   - **Go (Path A):** RT-DETR recall ≥ ~90% on speech bubbles AND Hayai v2.7 reads KO, ZH-Hans, and ZH-Hant cleanly enough to translate (comparable to its JA quality on printed bubbles) without blowing the 128-token cap.
   - **Go (Path B):** RT-DETR recall passes, AND Hayai v2.7 falls clearly behind PP-OCRv5/v6 on KO or ZH (especially Simplified Chinese), while PP-OCRv5/v6 + `PP-OCRv6_tiny_det` passes.
   - **Write ADR-0027** and update `CONTEXT.md` + `AGENTS.md` before opening implementation issues.

---

### Workstream-by-workstream implementation plan

#### Comparison: Path A vs. Path B total effort

| Dimension | Path A (Hayai v2.7 reads JA + KO + ZH) | Path B (Hayai for JA + PP-OCRv5/v6 CTC + `PP-OCRv6_tiny_det` for KO/ZH) |
|---|---|---|
| **Overall T-shirt size** | **M** | **L** |
| **Estimated PRs / issues** | **6–8 focused PRs** (incl. 1–2 in `yomu-private`) | **14–18 focused PRs** (incl. 1–2 in `yomu-private`) |
| **Extra on-device download** | **0 MB** | ~15–22 MB per added source language (+ 1.8 MB shared line det) |
| **Highest-risk component** | Prompt/filter/UI plumbing + R→L/L→R reading order (low risk) | Multi-OCR hot-swap, DB/minAreaRect line-det postprocessing in Kotlin, vertical rotation & confidence calibration (high risk) |

#### Detailed workstreams

| # | Workstream | Path | T-shirt | Est. PRs | Primary files touched | Dependencies | Risk |
|---|---|---|---|---:|---|---|---|
| **W1** | **Core `SourceLanguage` model, script filters, reading order & line-length cap** | A & B | **S** | 2 | `core/.../SourceLanguage.kt` (new), `TranslationSlot.kt`, `Constants.kt`; `pipeline/.../TranslationEngine.kt`, `BubbleReads.kt`, `TranslationPipeline.kt`, `context/ContextAssembler.kt`; `ml/.../BatchReplyGrammar.kt` | ADR-0027 | **Low.** Pure Kotlin + unit tests (no device test needed per `AGENTS.md`). |
| **W2** | **Translation prompts, LLM source-compatibility & `LlmModelCatalog`** | A & B | **S** | 2 | `ml/.../IdKeyedPage.kt`, `LlamaTranslationBridge.kt`, `NetworkTranslationSlot.kt`; `app/.../LlmModelCatalog.kt`, `ModelSlotSelection.kt`, `LanguageSwitch.kt` | W1 | **Low–Medium.** Parameterize `MINISTRAL_SYSTEM_MESSAGE`, gate `CAT-Translate` to `JA` only, extend `LanguageSwitch.Offer` and `LlmModelCatalog.recommended()`. |
| **W3** | **Persistence: PageRecall, Recent (Room), PageReport & Glossary copy** | A & B | **XS** | 1 | `app/.../PageRecall.kt`, `OverlayService.kt`, `SessionManager.kt`, `PageReport.kt`, `RecentText.kt` | W1 | **Low.** `TranslationEntity` already has `sourceLanguage`; no Room migration needed. |
| **W4** | **UI / UX: Source selector across Home, Setup, Settings & Overlay** | A & B | **M** | 2 | `SourceLanguageStore.kt` (new), `LanguageSheet.kt`, `ReadingChoices.kt`, `SetupScreen.kt`, `SetupKitStep.kt`, `SetupProgress.kt`, `ReadingHero.kt`, `TranslatorSettings.kt`, `AdvancedSettings.kt`, `NameGlossarySettings.kt`, `OverlayLanguageSwitch.kt`, `BubbleCard.kt`, `BubbleNameFields.kt`, `TranslationStatusOverlay.kt` | W1, W2, W3 | **Medium.** Needs on-device Compose + overlay verification (`uiautomator dump --windows`). Keep Setup simple (default JA, source selector accessible without adding a 4th step). |
| **W5** | **`yomu-private` Cloud translator support** | A & B | **XS** | 1–2 | `yomu-private`: `CloudTranslationSlot.kt`, `PageRequest.kt`, `TranslationProvider.kt`, `ReplyCleanup.kt`, `TranslateRoute.kt` | W1 (shared `SourceLanguage.code` contract) | **Low.** Deploy server with optional `sourceLanguage` (default `"ja"`) *before* shipping updated Android client. |
| **W6** | **Multi-OCR runtime: `OcrReader` abstraction, DB line detector & CTC recognizer** | **B only** | **L** | 4–5 | `ml/.../OnnxRuntime.kt` (generic dynamic-shape tensor run); `pipeline/.../ocr/`: `OcrReader` interface, `HayaiOcrReader`, `DbLineDetector` (prob-map binarization, contour/connected-component unclip, min-area rect, 90° vertical rotation, line sort), `CtcLineOcrReader` (48 px resize, normalize, CTC greedy decode, dict loader, KO `" "` vs ZH `""` join, per-engine confidence threshold), `ModelPaths.kt` | Phase 0 spike confirms Path B; W1 | **High.** Writing accurate DBNet polygon/unclip post-processing in Kotlin without OpenCV (pure bitmap/connected-components + polygon expansion) is nontrivial; must be parity-tested against the Python desktop spike on real crops. |
| **W7** | **OCR model catalog, pinned ONNX hosting, on-demand download & overlay hot-swap** | **B only** | **M** | 3–4 | Own HF export repo (per ADR-0014 / #519) or pinned PaddlePaddle ONNX revisions; `ModelManager.kt`, `ModelSlotSelection.kt`, `ReadingModelSelection.kt`, `OverlayService.kt` (live reload OCR on source switch), `SetupDownload.kt`, on-demand download prompt when switching source in Home/Settings/Overlay | W4, W6 | **Medium–High.** Must ensure single source of truth (`SourceLanguage` → OCR model), handle mid-session download & hot-swap cleanly, and never leave `OverlayService` holding a stale `OrtSession` or missing file. |

---

## Biggest technical risks and open unknowns

1. **Simplified Chinese accuracy & speed on Hayai v2.7 (Path A vs. B hinge):** Shipped `hayai_tokenizer.json` has only 31/77 strict Simplified-only probe characters as single tokens (missing `这, 们, 没, 说, 对, 么, 个, 还, 给`). Even though byte-level BPE can decode them in 2–3 tokens each, multi-byte generation increases decode steps (risking `MAX_LENGTH = 128` truncation on long Chinese captions) and may signal lighter Simplified Chinese training weight in revision `5289b2c`. **Resolved by Phase 0 spike.**
2. **Color-webtoon line splitting (if Path B):** Heuristic ink-row projection fails on colored/dark/textured webtoon bubbles and floating `text_free` narration; conversely, shipping `PP-OCRv6_tiny_det` (1.8 MB) requires implementing DBNet probability-map binarization + box unclipping + vertical column ordering in pure Kotlin (no OpenCV dependency in Yomu). **Prototype & parity-check in Phase 0 if Path B triggers.**
3. **Vertical Traditional Chinese manhua (both OCR & reading order):** Print-style TW/HK manhua reads R→L in vertical columns, whereas mainland Chinese manhua and Korean webtoons read L→R in horizontal lines.
   - Under Path A, Hayai handles both vertical and horizontal crops natively.
   - Under Path B, vertical columns require height/width rotation (`H/W > 1.5` → 90° CCW) and R→L column ordering inside bubbles.
   - In `ContextAssembler`, defaulting Chinese to L→R will reverse bubble order on R→L Traditional print manhua unless a reading-direction override is offered.
4. **RT-DETR v4-s recall on webtoons under `text_free >= 0.50`:** Webtoons use borderless thoughts, floating narration, and colored captions over full-bleed art far more than B&W manga. If the 0.50 floor drops real narration while lowering it admits Android UI chrome, the `readsAs(sourceLanguage)` Latin-ratio filter may need to carry more weight (just as ADR-0020 did for Google Photos' "Share"). **Resolved by Phase 0 spike.**
5. **Dark-gutter webtoons in `PaperMask`:** `PAPER_LUMINANCE = 200` does not split black-gutter webtoon panels. Single-column vertical scroll webtoons degrade gracefully to top-to-bottom order (losing only `---` panel markers), but multi-column dark-gutter pages could order bubbles inaccurately.
6. **Korean name glossary inflection & Cloud name suggestions:** Exact substring replacement works when the reader enters a bare Korean stem (`철수` inside `철수가`), but fails if a reader or Cloud's `suggestNames` saves the inflected form (`철수가`). Updating `NAMES_INSTRUCTION` in `yomu-private` and adding a short hint in the glossary UI mitigates this without adding a morphological analyzer.
7. **On-demand OCR download UX (Path B only):** Switching source language in the overlay reading panel while the target language's OCR pack isn't downloaded yet creates a new failure/download state the overlay doesn't handle today (today only LLM swaps trigger pending downloads via `LanguageSwitch.Offer` from Chrome). Path A avoids this UX completely.
8. **Small-LLM Korean & Chinese translation quality at 0.8B–1.5B:** `Qwen2.5 1.5B` and `Qwen3.5 0.8B` document KO and ZH support, and Chinese is Qwen's home language (likely *stronger* than Japanese), whereas 0.8B–1.5B Korean→non-English (e.g., KO→RU or KO→PT-BR) quality is unmeasured on manga dialogue. Phase 0 should eye-check at least `Qwen2.5 1.5B` on KO and ZH pages (and note `Hy-MT2 1.8B` as a strong ZH/KO-capable option already in the catalog).

---

## Part D: Phase 0 empirical spike results (`spike-434`)

Run on desktop CPU (macOS Apple Silicon, Python 3.13, `onnxruntime 1.32.0`, 4 intra-op threads, `llama-cli b9430`), 2026-12-11. Scripts live on local branch `spike/434-source-languages` (tag `spike-434`, `scripts/spike-434/`). No test pages or downloaded weights were committed to the repository.

### D.1 Test corpus (separated by provenance)

| Subset | Type & provenance | Count | What it tests |
|---|---|---:|---|
| `ko_pc` | **Real** full-color comic pages, Pepper&Carrot E06 & E11 (`kr`, CC-BY 4.0, 1200×1660) + `.svg` transcripts | 8 pages (46 scored crops) | Hand-lettered Korean comic brush font, multi-line bubbles, exact ground truth |
| `zh_hans_pc` | **Real** full-color comic pages, Pepper&Carrot E06 & E11 (`cn`, CC-BY 4.0, 1200×1660) + `.svg` transcripts | 8 pages (45 scored crops) | Real Simplified Chinese comic font with high-frequency Simplified chars, exact ground truth |
| `webtoon_viewports` | **Real** vertical-scroll webtoon strips (`ayankandar2/manhwa-archive`, 800×9400) sliced to phone-aspect `800×1760` (1:2.2) | 8 viewports (20 bubbles) | RT-DETR v4-s recall, chained double bubbles, narration boxes & unboxed notes on vertical webtoon layouts *(English-typeset art; detector check only)* |
| `ko_ward_sfx` | **Real** Korean webtoon SFX panels (`KyungsuLee/WARD-Webtoon-SFX-dataset`, MIT) | 8 panels | False-positive rejection of colored Hangul SFX under `text_free >= 0.50` |
| `ko_colored` | **Controlled synthetic** (`AppleSDGothicNeo`, white-on-dark, gradient pink/blue/gold) | 6 crops | Dark/colored webtoon bubbles: Hayai vs. `PP-OCRv6_tiny_det` vs. ink-row projection |
| `zh_hans_long` | **Controlled synthetic** (`Heiti SC`, 45–80 chars packed with `这,们,没,说,对,么,个,还,给`) | 6 crops | Long Simplified Chinese narration + Hayai `MAX_LENGTH = 128` token budget |
| `zh_hant_horiz` | **Controlled synthetic** (`Heiti TC` & `Songti TC`, white + dark/gradient bubbles) | 10 crops | Horizontal Traditional Chinese (strict Traditional-only characters) |
| `zh_hant_vert` | **Controlled synthetic** (`Heiti TC` & `Songti TC`, 2–3 vertical R→L columns) | 10 crops | Vertical R→L print-style Traditional Chinese manhua |

### D.2 Check 1 — RT-DETR v4-s (`rtdetr_v4s_int8.onnx`) detector recall

Exact replica of `OnnxRuntime.kt` + `BubbleDetector.kt` (640×640 bilinear stretch, `text_bubble >= 0.25`, `text_free >= 0.50`, IoU 0.80 / containment 0.90 NMS with #370 swallow swap), verified by visual inspection of every annotated overlay:

| Subset | Pages | `text_bubble` | `text_free` (≥0.50) | Borderline `text_free` [0.35–0.50) | By-eye recall / notes | Median CPU ms |
|---|---:|---:|---:|---:|---|---:|
| `webtoon_viewports` (800×1760) | 8 | 20 | 0 | 1 (`TOCK` SFX) | **20/20 (100%)** speech/narration bubbles recalled; 0 merges on chained double webtoon bubbles; 0 false positives (tilted in-scene newspaper ignored) | 67.3 |
| `ko_ward_sfx` (MIT Korean webtoon) | 8 | 0 | 0 | 2 (colored SFX) | **0/8 false positives** at `text_free >= 0.50`; lowering floor to 0.35 admits colored Hangul SFX | 66.9 |
| `ko_pc` (real Korean comic) | 8 | 46 | 1 | 8 (SFX + 1 art flower stem) | Clean recall on all dialogue bubbles + footnote (`0.73`); borderline `[0.35–0.50)` is mostly SFX and art | 68.0 |
| `zh_hans_pc` (real Simplified Chinese) | 8 | 44 | 4 | 3 | Clean recall on all dialogue bubbles; empty speech bubble in `cn_E06P01` not falsely boxed | 67.5 |

**Detector verdict:** **PASS.** Shipped `rtdetr_v4s_int8.onnx` (ADR-0020) works cleanly on phone-aspect webtoons, Korean, and Chinese without any model or threshold changes. Keep `text_free >= 0.50`.

### D.3 Check 2 — Head-to-head OCR benchmark

Arms tested on identical crops (same 4-thread CPU session):
- **`hayai`:** Yomu's shipped `artsaraiva/hayai-ocr-v2.7-onnx@faa0433` (199 MB, already shipped — **0 MB extra**), exact `PatchGrid.kt` 192-patch cap.
- **`ppv5_db`:** `PaddlePaddle/PP-OCRv6_tiny_det_onnx@2ba1506c` (1.7 MB) + `monkt/paddleocr-onnx@7b02d0a3` `korean_PP-OCRv5_mobile_rec` (13 MB) for KO / `PaddlePaddle/PP-OCRv5_mobile_rec_onnx@ed152b8b` (16 MB) for ZH. Vertical columns (`H > 1.5 W`) rotated 90° CCW; KO joined with `" "`, ZH with `""`.
- **`ppv5_ink`:** Heuristic horizontal ink-row projection + PP-OCRv5 mobile rec (tests the fork's splitter design).
- **`ppv6_db`:** `PP-OCRv6_tiny_det_onnx` (1.7 MB) + `PaddlePaddle/PP-OCRv6_small_rec_onnx@b8f84f0b` (20.2 MB) — Chinese subsets only (PP-OCRv6 has no Hangul).

| Subset | Arm | CER (raw) | CER (no-punct) | Exact (no-punct) | Mean conf | Conf <0.85 | Median ms | Extra |
|---|---|---:|---:|---:|---:|---:|---:|---:|
| **`ko_pc`** *(real, n=46)* | **`hayai`** | **4.90%** | **5.19%** | **35/46 (76%)** | 0.910 | 6/46 | 51.0 | max 33 tok (0 capped) |
| `ko_pc` *(real, n=46)* | `ppv5_db` | 19.79% | 8.47% | 19/46 (41%) | 0.841 | 20/46 | 14.3 | 2.6 lines |
| `ko_pc` *(real, n=46)* | `ppv5_ink` | 19.34% | 9.56% | 17/46 (37%) | 0.817 | 31/46 | 11.7 | 2.3 lines |
| **`ko_colored`** *(stress, n=6)* | **`hayai`** | **0.00%** | **0.00%** | **6/6 (100%)** | 0.978 | 0/6 | 46.0 | max 20 tok (0 capped) |
| `ko_colored` *(stress, n=6)* | `ppv5_db` | 2.41% | 0.87% | 5/6 (83%) | 0.986 | 0/6 | 15.6 | 2.3 lines |
| `ko_colored` *(stress, n=6)* | `ppv5_ink` | 56.02% | 55.65% | 2/6 (33%) | 0.551 | 3/6 | 8.2 | 1.5 lines (breaks on dark bg) |
| `zh_hans_pc` *(real, n=45)* | `hayai` | 11.27% | 11.71% | 21/45 (47%) | 0.920 | 6/45 | 51.4 | max 47 tok (0 capped) |
| `zh_hans_pc` *(real, n=45)* | `ppv5_db` | 2.79% | 0.98% | 40/45 (89%) | 0.967 | 1/45 | 15.2 | 2.0 lines |
| `zh_hans_pc` *(real, n=45)* | `ppv5_ink` | 3.71% | 2.28% | 38/45 (84%) | 0.948 | 5/45 | 13.2 | 2.0 lines |
| **`zh_hans_pc`** *(real, n=45)* | **`ppv6_db`** | **0.93%** | **0.49%** | **43/45 (96%)** | **0.991** | **0/45** | **14.3** | 2.0 lines |
| `zh_hans_long` *(stress, n=6)* | `hayai` | 18.55% | 18.79% | 0/6 (0%) | 0.856 | 2/6 | 100.7 | max 68 tok (0 capped) |
| `zh_hans_long` *(stress, n=6)* | `ppv5_db` | 0.94% | 0.00% | 6/6 (100%) | 0.989 | 0/6 | 41.5 | 3.5 lines |
| **`zh_hans_long`** *(stress, n=6)* | **`ppv6_db`** | **0.94%** | **0.00%** | **6/6 (100%)** | **0.997** | **0/6** | **38.4** | 3.5 lines |
| `zh_hant_horiz` *(stress, n=10)* | `hayai` | 2.67% | 2.99% | 7/10 (70%) | 0.973 | 0/10 | 51.4 | max 22 tok |
| `zh_hant_horiz` *(stress, n=10)* | `ppv5_db` | 0.00% | 0.00% | 10/10 (100%) | 0.983 | 0/10 | 16.1 | 2.0 lines |
| `zh_hant_horiz` *(stress, n=10)* | `ppv5_ink` | 5.88% | 6.59% | 7/10 (70%) | 0.933 | 2/10 | 14.8 | 1.9 lines (drops dark bg) |
| **`zh_hant_horiz`** *(stress, n=10)* | **`ppv6_db`** | **0.00%** | **0.00%** | **10/10 (100%)** | **0.996** | **0/10** | **14.7** | 2.0 lines |
| **`zh_hant_vert`** *(stress, n=10)* | **`hayai`** | **0.00%** | **0.00%** | **10/10 (100%)** | **0.976** | **0/10** | 49.9 | max 19 tok |
| `zh_hant_vert` *(stress, n=10)* | `ppv5_db` | 1.84% | 1.35% | 8/10 (80%) | 0.957 | 0/10 | 17.0 | 2.8 lines |
| `zh_hant_vert` *(stress, n=10)* | `ppv5_ink` | 90.80% | 89.86% | 0/10 (0%) | 0.821 | 6/10 | 16.6 | 4.3 lines (completely fails) |
| **`zh_hant_vert`** *(stress, n=10)* | **`ppv6_db`** | **1.84%** | **0.68%** | **9/10 (90%)** | **0.972** | **0/10** | **15.4** | 2.8 lines |

**Key OCR findings:**
1. **Korean belongs on shipped `Hayai OCR v2.7` (0 MB extra).** Hayai cuts raw CER by **4×** versus `korean_PP-OCRv5_mobile_rec` on real hand-lettered Korean comic bubbles (4.90% vs. 19.79%), preserves native Hangul word spacing cleanly, and gets **100%** on dark/colored webtoon bubbles. Its rare failure mode is short bold/stylized Hangul occasionally misread as katakana (`코모나!` → `ヨロレト!`), and 2 of 3 such reads in `E06P01–P02` already fell below `0.85` (plus the new `readsAs(KOREAN)` script gate will catch pure-katakana hallucinations even when confidence ≥ 0.85!).
2. **Mandarin Chinese belongs on `PP-OCRv6_tiny_det` (1.7 MB) + `PP-OCRv6_small_rec` (20.2 MB).** Hayai's Simplified Chinese errors are not just token-budget truncation (`max_tok = 68 < 128`) — it actively substitutes Japanese/Traditional kanji at >0.90 confidence (`什么` → `力付ム`, `呢` → `呪`, `糟糕` → `精糕`, `关` → `美`, `萝卜头` → `夢ト头`), which sails past the 0.85 gate and poisons translation. `PP-OCRv6_small_rec` + `PP-OCRv6_tiny_det` hits **96% exact (0.49% no-punct CER)** on real Simplified Chinese, **100%** on long Simplified & horizontal Traditional, and **90%** on vertical Traditional, at **3.6× faster CPU speed**.
3. **Ink-row projection (`ppv5_ink`, fork #446's splitter) is definitively rejected.** It collapses to **56.0% CER** on dark/colored webtoon bubbles and **90.8% CER** on vertical Traditional Chinese columns. `PP-OCRv6_tiny_det` costs only **1.7 MB** (Apache-2.0) and handles dark bubbles, gradients, and vertical columns cleanly.

### D.4 Check 3 — Default LLM sanity check (`Qwen2.5 1.5B` & `Qwen3 4B 2507`)

Real OCR outputs from `kr_E06P01`, `kr_E11P01` (Hayai reads) and `cn_E06P01`, `cn_E11P01` (`ppv6_db` reads) run through desktop `llama-cli` with parameterized `IdKeyedPage` prompts and `BatchReplyGrammar` (`--temp 0.1 --top-p 0.9 --seed 42`):

| Model | Source & pages | Target | Result |
|---|---|---|---|
| `Qwen2.5 1.5B Q4_K_M` *(shipped default)* | Chinese (`cn_E06P01`, `cn_E11P01`) | English | **13/13 lines clean**, accurate, zero residue, zero looping (`"Awful, I forgot to close the windows before going to bed again..."`, `"To be a real Chaos Witch, you must possess an aura..."`). |
| `Qwen2.5 1.5B Q4_K_M` | Chinese (`cn_E06P01`, `cn_E11P01`) | Brazilian Portuguese | **13/13 lines fluent**, zero residue, zero looping (minor fantasy-name drift on `小辣椒`, solved by Name Glossary). |
| `Qwen2.5 1.5B Q4_K_M` | Korean (`kr_E06P01`, `kr_E11P01`) | English | **Degraded on dense dialogue:** `kr_E06P01` had 5/6 usable lines (mistranslated slang `에이 씨` as `"Mrs. Lee"`), but `kr_E11P01` collapsed into **romanized Korean repetition loops** on lines `[2]`–`[3]` (`"Kayaen malilgi, ... kongmyeot'na kongmyeot'na..."` until the line cap). |
| `Qwen2.5 1.5B Q4_K_M` | Korean (`kr_E06P01`, `kr_E11P01`) | Brazilian Portuguese | **Degraded on dense dialogue:** `kr_E11P01` line `[3]` looped (`"... Mas você, você, você..."` to line cap). |
| `Qwen3 4B 2507 Q4_K_M` | Korean (`kr_E11P01`) | English & PT-BR | **12/12 lines clean**, accurate, zero looping, zero residue (`"Pepper, you are a disgrace to our Kaosa."`, `"Kaeyen is right—after all, if you're a witch of Kaosa, you should command fear, loyalty, and reverence."`). |

**LLM finding to carry into Stage 1:** Chinese runs cleanly on the shipped `Qwen2.5 1.5B` default. Korean exposes a real weakness in `Qwen2.5 1.5B` on multi-clause Korean dialogue (even though maker docs list Korean), whereas `Qwen3 4B 2507` handles it cleanly. Before locking the Korean ladder recommendation on 4–6 GB phones, run a quick 10-minute check of `Qwen3.5 0.8B`, `Qwen3.5 2B`, and `Hy-MT2 1.8B` on `kr_E11P01` (they are already in `LlmModelCatalog.kt`).

### D.5 Final Go / No-Go and Revised Two-Stage Execution Plan

**Decision: GO — split into two independent, shippable stages (documented in draft [ADR-0027](../adr/0027-korean-and-chinese-source-languages.md)):**

1. **Stage 1 — Korean (Path A, M / 6–8 PRs, 0 MB extra OCR):**
   - Ships `SourceLanguage` (`JAPANESE`, `KOREAN`), source-aware script filter (`readsAs` + `deadTranslationReason`), `ReadingDirection` (`L→R` for Korean), parameterized prompts & CAT-Translate gate, `PageRecall` / `Recent` / `PageReport` updates, Chrome + Overlay source picker, and `yomu-private` Cloud `sourceLanguage` support.
   - Uses shipped `Hayai OCR v2.7` (**0 MB** extra download, better than `korean_PP-OCRv5_mobile_rec`).
   - Quick pre-flight before Stage 1 ladder PR: verify `Hy-MT2 1.8B` / `Qwen3.5 2B` on Korean dialogue.
2. **Stage 2 — Mandarin Chinese, Simplified & Traditional (Path B, +7–8 PRs, 21.9 MB on-demand pack):**
   - Adds `SourceLanguage.CHINESE`, `OcrReader` abstraction (`HayaiOcrReader` + `CtcLineOcrReader`), pure-Kotlin DBNet line detector (`PP-OCRv6_tiny_det`, 1.7 MB, Apache-2.0) + `PP-OCRv6_small_rec` (20.2 MB, Apache-2.0) with 90° CCW vertical-column rotation, on-demand download & overlay hot-swap, and an optional reading-direction override for R→L Traditional Chinese print manhua.
   - **Future payoff:** Because `PP-OCRv6_small_rec` covers 50 languages including English and Western European Latin scripts, Stage 2 builds the entire OCR engine needed for **Western comics** later at **0 MB additional download**.

---

## Sources

### Local repositories (read directly on disk)

- **`yomu-manga-translation-app` (`1505e4b`):**
  - Docs & ADRs: `CONTEXT.md`, `AGENTS.md`, `docs/adr/0014-quantization-deliverables-and-revision-pinning.md`, `docs/adr/0020-rtdetr-text-detector.md`, `docs/adr/0023-network-translator-on-a-server-the-reader-chooses.md`, `docs/adr/0024-hayai-ocr-reader.md`, `docs/adr/0026-recommend-a-model-from-a-curated-ladder.md`, `docs/research/2d-text-structure.md`, `docs/research/tech-scan-2026-11.md`, `docs/research/register-hints-target-languages.md`.
  - Fixtures: `scripts/speed-fixtures/models/vision/hayai_tokenizer.json` and `.url`.
  - `core/`: `Constants.kt`, `TargetLanguage.kt`, `TranslationSlot.kt`, `NameGlossary.kt`.
  - `ml/`: `build.gradle.kts`, `OnnxRuntime.kt`, `LlamaTranslationBridge.kt`, `NetworkTranslationSlot.kt`, `IdKeyedPage.kt`, `BatchReplyGrammar.kt`.
  - `pipeline/`: `TranslationPipeline.kt`, `BubbleReads.kt`, `ModelPaths.kt`, `bubble/BubbleDetector.kt`, `bubble/BubbleRenderBox.kt`, `ocr/OcrEngine.kt`, `ocr/OcrDecoding.kt`, `ocr/ByteLevelVocab.kt`, `context/ContextAssembler.kt`, `context/PaperMask.kt`, `translation/TranslationEngine.kt`, `typesetting/Typesetter.kt`.
  - `app/`: `di/PipelineModule.kt`, `db/AppDatabase.kt`, `db/entities/ModelEntity.kt`, `db/entities/TranslationEntity.kt`, `service/ModelManager.kt`, `service/ModelSlotSelection.kt`, `service/ReadingModelSelection.kt`, `service/LanguageSwitch.kt`, `service/PageRecall.kt`, `service/PageReport.kt`, `service/SessionManager.kt`, `service/OverlayService.kt`, `translation/LlmModelCatalog.kt`, `translation/TargetLanguageStore.kt`, `ui/home/ReadingChoices.kt`, `ui/home/SetupScreen.kt`, `ui/home/SetupSteps.kt`, `ui/home/SetupDownload.kt`, `ui/home/SetupKitStep.kt`, `ui/home/SetupProgress.kt`, `ui/home/ReadingHero.kt`, `ui/home/RecentText.kt`, `ui/settings/LanguageSheet.kt`, `ui/settings/TranslatorSettings.kt`, `ui/settings/AdvancedSettings.kt`, `ui/settings/NameGlossarySettings.kt`, `overlay/OverlayLanguageSwitch.kt`, `overlay/BubbleCard.kt`, `overlay/BubbleNameFields.kt`, `overlay/TranslationStatusOverlay.kt`.
- **`yomu-private` (`4bb449e`):**
  - `cloud/src/main/java/com/yomu/cloud/CloudTranslationSlot.kt`, `CloudNameSuggestions.kt`.
  - `server/src/main/kotlin/com/yomu/cloud/server/PageRequest.kt`, `TranslationProvider.kt`, `ReplyCleanup.kt`, `TranslateRoute.kt`, `ClaudeProvider.kt`, `OpenRouterProvider.kt`, `Sync.kt`.

### External primary sources

- **Detector:**
  - `ogkalu/comic-text-and-bubble-detector`: https://huggingface.co/ogkalu/comic-text-and-bubble-detector
- **OCR models & frameworks:**
  - Hayai OCR v2.7 Supernova: https://huggingface.co/JustANormalTinkerer/hayai-ocr-v2.7-supernova · Yomu ONNX export: https://huggingface.co/artsaraiva/hayai-ocr-v2.7-onnx · Dataset: https://huggingface.co/datasets/JustANormalTinkerer/hayai-synth-multilingual
  - PaddleOCR & PP-OCRv5: https://github.com/PaddlePaddle/PaddleOCR · https://huggingface.co/PaddlePaddle/PP-OCRv5_mobile_det_onnx · https://huggingface.co/PaddlePaddle/PP-OCRv5_mobile_rec_onnx · https://huggingface.co/PaddlePaddle/korean_PP-OCRv5_mobile_rec
  - PP-OCRv6: https://huggingface.co/PaddlePaddle/PP-OCRv6_tiny_det_onnx · https://huggingface.co/PaddlePaddle/PP-OCRv6_small_det_onnx · https://huggingface.co/PaddlePaddle/PP-OCRv6_small_rec_onnx · https://huggingface.co/PaddlePaddle/PP-OCRv6_tiny_rec_onnx
  - Baberu OCR: https://huggingface.co/genshiai-daichi/baberu-ocr
  - `manga-image-translator` (`48px_ctc` / `ocr_48px`): https://github.com/zyddnys/manga-image-translator
  - Comparable apps: https://github.com/ogkalu2/comic-translate · https://github.com/koharu-rs/koharu · https://github.com/fumetodev/FumetoReaderPlus
  - Rejected OCR alternatives: https://github.com/JaidedAI/EasyOCR · https://github.com/kakaobrain/pororo · https://github.com/baudm/parseq · https://github.com/datalab-to/surya · https://developers.google.com/ml-kit/vision/text-recognition/v2/android · https://developers.google.com/ml-kit/terms
- **Curated LLMs (language support verification):**
  - Qwen2.5: https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct
  - Qwen3: https://arxiv.org/abs/2505.09388 (Table 10)
  - Qwen3.5: https://qwen.ai/blog?id=qwen3.5
  - Ministral 3: https://docs.mistral.ai/resources/languages
  - Hy-MT2: https://huggingface.co/tencent/Hy-MT2-1.8B
  - Gemma 4: https://huggingface.co/google/gemma-4-E2B-it
  - Ternary-Bonsai: https://huggingface.co/prism-ml/Ternary-Bonsai-4B-gguf
  - CAT-Translate: https://huggingface.co/cyberagent/CAT-Translate-0.8b
