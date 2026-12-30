<div align="center">

# 読む Yomu

**Read any manga, manhwa or manhua. Offline by default. In one tap.**

On-device comic translation for Android, from Japanese, Korean or Chinese into English, Brazilian Portuguese, Spanish, French, German or Russian.
Tap once over any page, in any app, and read it in your language. Translation stays on your phone unless you point Yomu at your own server.

![Platform](https://img.shields.io/badge/platform-Android%208.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
![Inference](https://img.shields.io/badge/inference-ONNX%20Runtime%20%C2%B7%20llama.cpp-E4572E)
![Privacy](https://img.shields.io/badge/translation-on--device%20by%20default-2E2A24)

**[Download the latest APK](https://github.com/artsaraiva/yomu/releases/latest)**

<a href="https://play.google.com/store/apps/details?id=com.yomu.cloud"><img src="docs/images/badge-google-play.png" alt="Get it on Google Play" height="48"></a>&nbsp;&nbsp;<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.yomu.app%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fartsaraiva%2Fyomu%22%2C%22author%22%3A%22artsaraiva%22%2C%22name%22%3A%22Yomu%22%7D"><img src="docs/images/badge-obtainium.png" alt="Get it on Obtainium" height="48"></a>

</div>

> [!IMPORTANT]
> **Before you install**
> - **Android 8.0 or newer on a 64-bit ARM phone.** Yomu recommends Index-Translate 2B when it fits comfortably and a smaller Qwen model on lower-memory phones. [Tell us how yours does](https://github.com/artsaraiva/yomu/issues/new?template=bug_report.yml).
> - **Setup downloads about 1.5 GB with Index-Translate 2B** over Wi-Fi or mobile data. Allow about 2 GB of free storage. Reading Chinese adds a 22 MB reader, downloaded when you first pick it. After that, Yomu uses the network only if you point it at your own server.
> - **Speed depends on your phone and model.** On a Galaxy S23, Qwen2.5 1.5B took about 15 seconds per page and peaked at about 2 GB of RAM.
> - **Japanese, Korean or Chinese source**, read from the screen and chosen in *Read from*. Machine translation from a small on-device model makes mistakes, and the smallest models can garble dense Korean dialogue.

---

## See it in action

<p align="center">
  <img src="docs/images/demo.gif" alt="Screen recording: tapping the Yomu floating button over a Japanese manga page; bubbles are detected and read, then covered with English text" width="420">
</p>

<table>
  <tr>
    <th align="center">Before</th>
    <th align="center">After one tap</th>
  </tr>
  <tr>
    <td><img src="docs/images/demo-before.png" alt="A manga page with Japanese vertical text in its speech bubbles and the Yomu floating button" width="100%"></td>
    <td><img src="docs/images/demo-after.png" alt="The same manga page with each speech bubble covered by English text" width="100%"></td>
  </tr>
</table>

<sub>Unedited output from Qwen2.5 1.5B, recorded in real time on an Android emulator. The emulator runs on a desktop CPU, so a phone takes longer. Manga: ブラックジャックによろしく 佐藤秀峰 (Give My Regards to Black Jack, SHUHO SATO), used under the author's free secondary-use licence.</sub>

## Table of contents

- [Features](#features)
- [How it works](#how-it-works)
- [Models](#models)
- [Getting started](#getting-started)
- [Usage](#usage)
- [Project structure](#project-structure)
- [Testing](#testing)
- [Documentation](#documentation)
- [Contributing](#contributing)
- [License](#license)

## Features

- **Works over any app.** A floating button sits on top of your reader, browser or gallery. Yomu captures the screen only when you tap it, or while auto mode is on; frames never leave the phone.
- **Three source languages.** Japanese manga, Korean manhwa and webtoons, and Chinese manhua in Simplified or Traditional script. Each reads in its usual direction, which Settings › Advanced can override for a page laid out the other way.
- **Six target languages.** English, Brazilian Portuguese, Spanish, French, German or Russian. Switch from settings or the floating button.
- **On-device by default.** Bubble detection, OCR and translation all run locally, with no account and no network use after the model download.
- **Your own server, if you want one.** Point Yomu at an OpenAI-compatible server you run, or a hosted API you have a key for, to translate with a model too big for a phone. Only the page's text is sent, and only after you agree to it.
- **Page-level context.** Models such as Index-Translate 2B can translate bubbles together in reading order, giving them context for pronouns and tone. Others, including Hy-MT2 1.8B, translate one line at a time.
- **Manga-aware typesetting.** Font size and line wrapping are fitted to each bubble's bounds.
- **Choice of model.** Pick from a curated list of GGUF translation models. Yomu checks each model against your phone’s memory and the languages you choose.
- **Cancel any time.** Tap the floating button again to stop a translation that's still running.
- **Tunable.** Bubble confidence threshold, font scale, generation profile, resource limits, and a live resource readout.

## How it works

```mermaid
flowchart LR
    A[Tap floating button] --> B[Screen capture<br/><sub>MediaProjection</sub>]
    B --> C[Bubble detection<br/><sub>RT-DETR v4-s · ONNX</sub>]
    C --> D[OCR per bubble<br/><sub>Hayai OCR · ONNX</sub>]
    D --> E[Context assembly<br/><sub>panels + reading order</sub>]
    E --> F[Translation<br/><sub>GGUF LLM · llama.cpp</sub>]
    F --> G[Typesetting]
    G --> H[Overlay on the live page]
```

| Stage | Where | What it does |
|---|---|---|
| Capture | `app/capture` | Grabs a single frame of the screen through `MediaProjection` |
| Detection | `pipeline/bubble` | Finds text inside and outside speech bubbles with an RT-DETR detector |
| OCR | `pipeline/ocr` | Reads each cropped bubble, kept in shape, with a manga-specialised vision–language reader |
| Context | `pipeline/context` | Groups bubbles into panels and orders them right-to-left, top-to-bottom |
| Translation | `ml/` | Translates in reading order, grouping bubbles into one request when the model supports it |
| Typesetting | `pipeline/typesetting` | Fits the translation around nearby bubbles and shortens the preview when space runs out |
| Render | `app/overlay` | Draws the typeset bubbles over the page in a system overlay window |

## Models

These instructions describe the current source. If you installed a release, check its [release notes](https://github.com/artsaraiva/yomu/releases) for the features it includes.

Setup downloads the detector, reader and one translation model. Each download is pinned to an exact Hugging Face revision. Existing installations keep their selected model. To switch, open **Settings → Translator** and select **Use recommended settings** or pick a model yourself.

- **For manga translation** lists dedicated translators. Index-Translate and Hy-MT2 handle multiple languages. The two CAT-Translate models cover Japanese to English. This label describes how Yomu uses these models. It doesn't imply they were trained specifically on manga.
- **General models** includes Qwen and Gemma. A Qwen model may be the recommended choice for your languages and available memory.

Turn on **Show all models** in Settings to see more options.

| Slot | Model | Licence |
|---|---|---|
| Bubble detection | [`ogkalu/comic-text-and-bubble-detector`](https://huggingface.co/ogkalu/comic-text-and-bubble-detector/tree/16e8a622f91fabc6b5b65c96d32d1183f8843546) (RT-DETR v4-s, int8 ONNX) | Apache-2.0; see [ADR-0020](docs/adr/0020-rtdetr-text-detector.md) |
| OCR | [`artsaraiva/hayai-ocr-v2.7-onnx`](https://huggingface.co/artsaraiva/hayai-ocr-v2.7-onnx/tree/faa0433c8d5150f1745ea1e3b711ecc674498fdc) (Hayai v2.7, int4 prefill and int8 decode; Yomu's export of the weights) | Apache-2.0; see [ADR-0024](docs/adr/0024-hayai-ocr-reader.md) |
| Translation (recommended when it fits comfortably) | [Index-Translate 2B](https://huggingface.co/IndexTeam/Index-Translate-2B-GGUF/tree/3a0eca6ce931d88d00614d427ab3ed8ff0743902) Q4_K_M | Apache-2.0 |
| Translation (lower memory) | Qwen2.5 1.5B Instruct Q4_K_M | Apache-2.0 |
| Translation (lowest memory) | Qwen3.5 0.8B Q4_K_M | Apache-2.0 |
| Translation | CAT-Translate 1.4B Q4_K_M | MIT |
| Translation (low storage) | CAT-Translate 0.8B Q4_K_M | MIT |
| Translation (experimental, per line) | Hy-MT2 1.8B | Apache-2.0 |
| Translation (custom) | Any GGUF you provide. Allowed but unsupported. | Its own |

See [how Yomu recommends a model](docs/adr/0026-recommend-a-model-from-a-curated-ladder.md), [ADR-0010](docs/adr/0010-qwen-default-cat-demoted-to-floor.md), [ADR-0016](docs/adr/0016-llm-is-the-only-translator.md), [ADR-0001](docs/adr/0001-custom-model-permissiveness.md).

## Getting started

### Install

Install Yomu from [Google Play](https://play.google.com/store/apps/details?id=com.yomu.cloud), or download `yomu-<version>.apk` from the [latest release](https://github.com/artsaraiva/yomu/releases/latest) on your phone and open it. Android asks once to allow installs from your browser or file manager.

To get automatic updates directly from GitHub releases, install it with [Obtainium](https://github.com/ImranR98/Obtainium) instead: tap the badge above, or add `https://github.com/artsaraiva/yomu` as an app in Obtainium.

### Build from source

#### Requirements

| | |
|---|---|
| Android device | Android 8.0 (API 26) or newer, `arm64-v8a` or `x86_64` |
| JDK | 17 |
| Android SDK | compileSdk 36, plus NDK and CMake 3.22.1 (for llama.cpp) |
| Storage | about 2 GB free for setup with Index-Translate 2B |

#### Build

```bash
git clone --recursive https://github.com/artsaraiva/yomu.git
cd yomu

# Already cloned without --recursive? Fetch llama.cpp:
git submodule update --init --recursive

# local.properties must point at your SDK
echo "sdk.dir=$HOME/Library/Android/sdk" > local.properties

./gradlew assembleDebug
./gradlew installDebug
```

## Usage

1. **Open Yomu** and let setup download the detection, OCR and translation models.
2. **Grant permissions** when asked: *Display over other apps* for the floating button, and *Screen capture* for reading the page.
3. Tap **Start reading** on the Home screen and share your screen.
4. **Open a manga page** in any app.
5. **Tap the floating button.** Status appears while it runs, then translated bubbles cover the original ones.
6. **Tap again** to cancel a translation in progress. To stop the overlay, hold the button and tap *Stop reading*.

### When a bubble is shortened or missing

- **Text ends in an ellipsis (…).** When bubbles are close together, Yomu may shorten a translation to leave room for its neighbours. Tap the translated bubble to read the full text and see the original.
- **A bubble is missing.** Yomu can take a second look at one small, dark or red bubble per page when it finds the outline but misses the lettering. Tiny text and missed outlines can still slip through. Hold the floating button, tap **Translate part of the screen** and draw a box tightly around the text. If no bubble is detected inside the box, Yomu reads the whole selection as one bubble. The other translations stay visible on the same page.

Settings let you pick the source and target languages, switch translation models, adjust the bubble confidence threshold and font scale, and cap the CPU and memory the model uses.

## Project structure

```
yomu/
├── app/        Android app: Compose UI, overlay service, screen capture, model downloads (Hilt, Room)
├── pipeline/   Page pipeline: detection → OCR → context → translation → typesetting
├── ml/         Inference: ONNX Runtime wrapper, llama.cpp JNI bridge (llama.cpp as a submodule)
├── core/       Shared types, constants, Result
├── scripts/    Device speed benchmark
└── docs/       ADRs, design system, agent docs
```

## Testing

```bash
./gradlew lint test assembleDebug      # what CI runs on every pull request
./gradlew connectedAndroidTest         # instrumented tests (needs a device or emulator)
scripts/run-speed-benchmark.sh         # per-stage timings and peak memory for every catalog model
```

The speed benchmark only reports numbers and never fails on them. Run it on a real phone when you change a model or the inference runtime, since emulator timings don't match phones.

## Documentation

| Doc | Contents |
|---|---|
| [`CONTEXT.md`](CONTEXT.md) | Domain language: deliverable, fit budget, translation slot, typeset bubble |
| [`docs/adr/`](docs/adr) | Architecture decision records: why each model, threshold and trade-off was chosen |
| [`docs/design/paper-mache-visual-system.md`](docs/design/paper-mache-visual-system.md) | The paper-mâché visual system for the app's screens and overlay controls |
| [`AGENTS.md`](AGENTS.md) | Git, issue and code conventions |

## Contributing

Bug reports, ideas and pull requests are welcome. Ask questions in [Discussions](https://github.com/artsaraiva/yomu/discussions). [`CONTRIBUTING.md`](CONTRIBUTING.md) covers building, the issue-first workflow and what CI checks.

## License

Yomu is licensed under the [GNU Affero General Public License v3.0](LICENSE) ([ADR-0019](docs/adr/0019-yomu-is-agpl-open-source.md)). Contributors agree to a [contributor licence agreement](CLA.md) on their first pull request ([ADR-0021](docs/adr/0021-outside-contributions-need-a-cla.md)). Each model is covered by its own licence (see [Models](#models)).

<div align="center">
<sub>読む (yomu): "to read"</sub>
</div>
