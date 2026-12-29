# A correction for one bubble

**Offer a preview only after the reader confirms the intended input.** Two numerical lines improved across all three candidates. The same sound can mean pain or a request to stay. A substring rule would erase that distinction.

## Local probe

Run a local llama-server on the loopback interface as in `scripts/dialogue_eval.py`. Use a Japanese-to-English page report and the bubble number from its JSON. For example, if bubble 5 is a cry of pain, run

```sh
python3 scripts/reading_probe.py page.json 5 '痛いよ' --prompt index --confirm
```

Only the new reading is sent to the local process. The output shows original OCR, recorded translation, confirmed input and preview together. Discard the preview to undo. This tests single-line inference with no page context or automatic glossary. Comparing the reply to a recorded page alone cannot isolate the effect of editing.

## Paired check

On Mac llama.cpp 9430, run each side independently with the same model, prompt and seed. The two Index Q4_K_M models use greedy decoding, Hy-MT3 1.8B Q4_K_M uses temperature 0.7, top-k 20, top-p 0.6 and repetition penalty 1.05. Each row used seeds 7 and 19, one slot, 2,048 context tokens, a 128-token reply cap and no prompt cache. These six invented examples probe failures, not their frequency.

| Original | Confirmed input | Observed effect |
| --- | --- | --- |
| いてえっ！足を踏むなよ！ | 痛い！足を踏むなよ！ | All three conveyed pain after the change. The manga model changed foot to leg. |
| そのままここにいてーよ！ | そのままここにいてよ！ | All three kept the request to stay, including before editing. |
| すきなとこにすわりなよ | 好きなところに座りなよ | The manga model stopped forbidding the listener to sit. The others already offered a seat. |
| おれんち寄ってく？ | 俺の家に寄っていく？ | Standard Index went from asking to borrow a phone to inviting a visit. |
| あとみっかで卒業だ | あと三日で卒業だ | All three recovered the three days. Initially the answers included months and a calendar date. |
| きのうはにじかんしかねてない | 昨日は二時間しか寝ていない | All three recovered two hours of sleep. None retained the amount before editing. |

## Android integration boundary

The existing learning card edits a reading for lookup. Keep that action independent. A future translation preview should use a separate card action, a snapshot of the bubble id and current page, and the same inference lock as page translation. Run only on an explicit tap with the installed local model. Cancel on card close, reject stale replies, keep the old translation available on failure or undo, and keep the original OCR for copy, learning and reports. Never persist an inferred substitution into the names list. Check real pages with bilingual readers before considering automatic normalization.
