# Two alternatives to Index-Translate 2B

**Keep the manga fine-tune and Hy-MT3 out of the default picker for now.** Test the standard Index model in the Android pipeline under #468. The fine-tune did well on conversational Japanese here but supports only one translation direction. Hy-MT3 deserves an Android trial if we need another multilingual option. None of these results changes language routing.

## Reproduction

The inputs are the [newly written dialogue from #768](https://github.com/artsaraiva/yomu/blob/d3446372/scripts/dialogue_eval.py). Each run used 12 Japanese lines and four additional variants with glossary substitutions. One request per line, no image or context, Japanese to English, two seeds (7 and 19). All 96 requests returned nonempty text. This was a Mac replay with llama.cpp build 9430, not a phone speed test. We did not initialize a vision projector.

Use the Q4_K_M file at each revision below. The SHA-256 values were checked locally against the file metadata. Start one local server at a time and choose the matching prompt. The runner disables prompt caching and thinking, and caps each reply at 128 tokens.

```sh
llama-server -m "$MODEL" --host 127.0.0.1 --port 19876 -c 2048 -np 1 -t 2 --no-warmup
# In another shell, replace index with manga or hy for the other two files.
python3 scripts/dialogue_eval.py --prompt index --port 19876 --seeds 7 19 > replies.jsonl
```

| Prompt | Weights | SHA-256 |
| --- | --- | --- |
| index | [Index-Translate-2B.Q4_K_M.gguf](https://huggingface.co/IndexTeam/Index-Translate-2B-GGUF/tree/3a0eca6ce931d88d00614d427ab3ed8ff0743902) | `044b313d29342bd3b2c77cbb64023ca0d209bd9b3247763f9d162767ef2d746a` |
| manga | [index-translate-2b-manga-v1-Q4_K_M.gguf](https://huggingface.co/fumetodev/Index-Translate-2B-JP-Manga-Finetune-v1-GGUF/tree/f920fe5b75390165b5b3bac508e7aeee7f64db39) | `7f8475eb80dce562fdf7c7283d78fd79275f5e5f19ffcd1118f0d7e91021b5d5` |
| hy | [Hy-MT3-1.8B-Q4_K_M.gguf](https://huggingface.co/tencent/Hy-MT3-1.8B-GGUF/tree/02969629feae5b30a9c084179517a5de188f8862) | `bae6e591103654ff43ef0de7d1492f6e6df1f955505f6bb2cc52e86fc399a942` |

## What changed

| Prompt | Exact required names without glossary | With glossary | Replies differing across seeds |
| --- | ---: | ---: | ---: |
| Standard Index | 0/8 | 8/8 | 0/16 |
| Index JP Manga v1 | 4/8 | 8/8 | 0/16 |
| Hy-MT3 | 4/8 | 8/8 | 6/16 |

A match requires every specified name in a line, including the invented spelling Aobane Hospital. There are four such lines per seed. Unprompted failure to guess a chosen spelling is expected. Both Index models used greedy decoding, so their two runs repeated the same evidence. Hy-MT3 used temperature 0.7, top-p 0.6, top-k 20 and repetition penalty 1.05.

- Standard Index lost the ticket request, producing “Can you buy me two Chifu?” With the name supplied it asked Koharu for two tickets. Both alternatives kept the request without the glossary.
- Standard Index used two different hospital names on the two pages. The manga model kept Aoba throughout. Hy-MT3 also varied. All three kept the requested spelling after substitution.
- On the three-hour versus two-hour sleep comparison all three preserved the numbers. Only Hy-MT3 explicitly retained “older brother.” On the instruction to wait for the teacher or doctor, standard Index turned the professional into a gentleman.
- All three struggled with some colloquial readings. A clunk, a clang and a thud are all plausible without art. Review full pages before using these observations to justify a model change.

## Distribution and next checks

The [manga card](https://huggingface.co/fumetodev/Index-Translate-2B-JP-Manga-Finetune-v1-GGUF) describes Japanese dialogue to English, a specialized instruction and possible completions of truncated input. I could not verify the training corpus rights from that card. The [Hy-MT3 card](https://huggingface.co/tencent/Hy-MT3-1.8B) covers multiple language pairs, and the [GGUF release](https://huggingface.co/tencent/Hy-MT3-1.8B-GGUF) supplies a prompt close to the existing Hy-MT2 path. Both model pages list Apache 2.0. Check license files, attribution and provenance before redistribution. No weights are included here.

The Mac runtime loaded both files. Before offering either on Android, verify the pinned native loader and template, memory pressure, interrupted downloads and recovery, cold start and time to first bubble. Compare the same pages and languages against the available models, with human bilingual reviewers blinded to model identity. A handful of original lines cannot establish release quality.
