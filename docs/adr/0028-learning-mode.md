# Learning mode breaks a Japanese bubble into words, on the phone and without the LLM

**Status:** accepted, 2026-12-12. Decides [#326](https://github.com/artsaraiva/yomu/issues/326) on the evidence of [`docs/research/learning-mode.md`](../research/learning-mode.md).

A reader who switches **learning mode** on gets more from the bubble card (#553) of a Japanese page: furigana over the original text, a tap on any word for its reading and dictionary meanings, a button that reads the bubble aloud, a way to fix an OCR misread before looking words up, and a way to save a word. Saved words are listed in the app and go to AnkiDroid, to an Anki import file or to a Yomitan dictionary. None of it calls the translator, so it works the same with every model and with the network translator.

## Decisions

- **Japanese only at first.** Furigana and the word breakdown appear on pages whose source language is Japanese. Read aloud works for all three source languages where the phone has a voice. Chinese is a later step with CC-CEDICT, which carries pinyin in every entry. Korean waits until an openly licensed dictionary and an analyzer that runs on API 26 turn up.
- **Tokenizer: Kuromoji with IPADIC** (Apache-2.0), at commit `e18ff91` of `atilika/kuromoji` through JitPack. The 0.9.0 jar on Maven Central crashes on Android while loading its dictionary, and the fix on `master` was never released. Kuromoji gives each token's katakana reading and dictionary form. Lucene's Kuromoji needs API 33–34 (`VarHandle`, `ClassValue`) and Sudachi's smallest dictionary is 115 MB, so neither fits.
- **Dictionary: all of JMdict with English meanings, bundled.** 219,510 entries make a 42 MB SQLite database, about 19 MB compressed in the APK. The build makes it from a pinned release of `scriptin/jmdict-simplified` and checks its SHA-256, so nothing binary is committed and no Yomu-hosted download is needed. The common-entries set (5.6 MB) was rejected: manga is where the uncommon words are.
- **Meanings are in English for every target language.** JMdict has no Portuguese, and its German, Russian, Spanish and French are partial. The card says the meanings are English.
- **Lookup is a longest match over the tokenizer's dictionary forms**, so `気になる` is found as one entry and `食べられた` as `食べる`. No Yomitan-style deinflector: the tokenizer already does that work, and Yomitan's rule tables are GPL-3.0.
- **Furigana come from the tokenizer's readings**, only over tokens with kanji, drawn by a custom `ReplacementSpan`, since `android.text` has no ruby span up to API 36. They are drawn in the card, not over the typeset bubble on the page.
- **Read aloud is the platform's `TextToSpeech`** in the source language's locale. When the voice data is missing the card offers Android's own install screen; when the language is not supported the button says so. Speech uses the voice on the phone, never a network voice Yomu picks.
- **OCR misreads are fixed in the card.** An Edit button turns the original text into a field. The fix redoes the furigana and the word breakdown; it does not retranslate the page.
- **Saved words.** A word saved from the card keeps its dictionary form, reading, the meanings shown, and the bubble's original and translated text as its sentence. They are listed on a Saved words screen in the app.
- **Anki.** When AnkiDroid is installed, Yomu adds the note through its `AddContentApi` (`com.github.ankidroid:Anki-Android:api-v1.1.0`, LGPL-3.0, JitPack), after Android asks the reader for AnkiDroid's permission. Without AnkiDroid, or when the permission is refused, the Saved words screen still shares a tab-separated file with Anki's `#separator`, `#html`, `#notetype` and `#deck` headers, which Anki desktop and AnkiDroid import.
- **Yomitan.** Yomitan imports only dictionaries, so Saved words shares a personal dictionary zip (`index.json` format 3, `term_bank_1.json`) whose entries carry the reading, the meanings and the sentence. Its index carries the JMdict attribution.
- **What lives where.** The card does the learning over the manga; the app holds the Saved words screen, the exports and the learning mode switch in Settings. Learning mode is off by default, and nothing loads the tokenizer or the dictionary until it is on and a card opens.

## Two seams

Two small interfaces keep this testable and leave room for later features without editing the card.

- **`WordBreakdown`** turns a bubble's text and its source language into tokens, each with its surface text, reading, dictionary form and dictionary senses. The card, furigana, Saved words and both exports read only this type, so tests use a fake, and a Chinese breakdown later is a second implementation, not a change to the card.
- **Card actions.** The card's buttons (copy, add a name, read aloud, edit, learning) become a list of actions it draws, each saying whether it applies to the bubble and what it does. A new feature adds an action instead of another branch in the card's layout code.

## Licence and attribution

- **JMdict** is CC BY-SA 4.0 from the Electronic Dictionary Research and Development Group. EDRDG asks for an acknowledgement on its own screen reached from a menu, not only a splash, and for the dictionary to be kept up to date. About gets a "Dictionary" entry with that acknowledgement, and the pinned JMdict release is refreshed before each release of Yomu.
- **Kuromoji and IPADIC** are Apache-2.0 and the IPADIC licence; both are credited in About.
- **The AnkiDroid API library** is LGPL-3.0, used as a separate, unmodified library, which is compatible with Yomu's AGPL-3.0 ([ADR-0019](0019-yomu-is-agpl-open-source.md)).

## Considered Options

- **Common JMdict entries bundled, the full set downloaded.** Rejected: it needs a hosted file and download UI for 14 MB, and the bundled set misses the words manga uses most.
- **Everything downloaded on first use, like a model.** Rejected for the same hosting and UI cost; learning mode should work the moment it is switched on.
- **Ask the LLM for readings and meanings.** Rejected: small models get readings wrong, it is slow, and learning mode should not depend on which model or translator the reader chose.
- **Open a word breakdown screen in the app instead of the card.** Rejected: it takes the reader off the page.
- **Files only, no AnkiDroid API.** Rejected: one tap into AnkiDroid is the common case on a phone, and the file export stays for everyone else.

## Consequences

- The APK grows by about 32 MB (JMdict about 19 MB, Kuromoji's IPADIC about 13 MB). Measure the release build and the tokenizer's heap with the overlay running before 1.0.
- The build downloads the pinned JMdict release, about 12 MB, once per clean build.
- The manifest gains `<queries>` for `com.ichi2.anki` and the `TTS_SERVICE` intent, and the AnkiDroid permission.
- A Chinese breakdown is a follow-up issue, not part of this ADR.
