# Spike #434: Source languages beyond Japanese (Korean & Mandarin Chinese)

Desktop scripts only. Full write-up is in `docs/research/source-languages-ko-zh.md` (Part D) and issue `#434`.

Setup, with `$W` as a work folder outside the repo:

- `uv venv $W/.venv && uv pip install -p $W/.venv onnxruntime numpy pillow tokenizers opencv-python-headless pyclipper shapely pyyaml`
- Vision models in `$YOMU_REPO/scripts/speed-fixtures/models/vision/`:
  - `rtdetr_v4s_int8.onnx` (ADR-0020)
  - `hayai_prefill_int4.onnx`, `hayai_decode_int8.onnx`, `hayai_pos_embedding.npy`, `hayai_tokenizer.json` (ADR-0024)
- PP-OCRv5/v6 ONNX models downloaded under `$W/dl/`:
  - `ppocrv6_tiny_det/`: `inference.onnx`, `inference.yml` from `PaddlePaddle/PP-OCRv6_tiny_det_onnx@2ba1506c0380`
  - `ppocrv5_zh_rec/`: `inference.onnx`, `inference.yml` from `PaddlePaddle/PP-OCRv5_mobile_rec_onnx@ed152b8b495f`
  - `ppocrv6_small_rec/`: `inference.onnx`, `inference.yml` from `PaddlePaddle/PP-OCRv6_small_rec_onnx@b8f84f0b80c5`
  - `ppocrv5_ko_rec/`: `rec.onnx`, `dict.txt`, `config.json` from `monkt/paddleocr-onnx@7b02d0a30a07` (`languages/korean/`)
- Test pages under `$W/pages/` (never committed to the repo):
  - `ko_pc/`, `zh_hans_pc/`: Pepper&Carrot episodes 6 & 11 (`kr` and `cn`, CC-BY 4.0) + `.svg` ground truth
  - `ko_webtoon/`: `KyungsuLee/WARD-Webtoon-SFX-dataset` (MIT)
  - `ko_manhwa_hf/`: `ayankandar2/manhwa-archive` vertical webtoon strips (for RT-DETR phone-viewport layout recall)

Run with `SPIKE_WORK=$W`:

1. `prepare_corpus.py`: slices 8 phone-aspect (`800×1760`) webtoon viewports and builds 32 controlled stress crops (`zh_hant_horiz`, `zh_hant_vert`, `zh_hans_long`, `ko_colored`).
2. `run_detector.py`: runs Yomu's exact RT-DETR v4-s path and writes annotated overlays (`$W/out/det_vis/`) and crops (`$W/out/crops/`).
3. `run_ocr_benchmark.py`: runs `hayai`, `ppv5_db`, `ppv5_ink`, and `ppv6_db` over all detected and stress crops and prints the CER / exact / confidence / latency tables.
4. `run_llm_sanity.py`: runs real OCR outputs from `kr_E06P01`, `kr_E11P01`, `cn_E06P01`, and `cn_E11P01` through `qwen25_1.5b_instruct_q4_k_m.gguf` via `llama-cli` with parameterized `IdKeyedPage` prompts and `BatchReplyGrammar`.
