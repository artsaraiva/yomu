# Learning mode: tokenizer, dictionary, flashcards, speech and furigana (#326)

Desk research, 2026-12-12, for the learning mode in #326: tap a word in a translated bubble, see its reading and meanings, hear it, save it, and send saved words to Anki or Yomitan.

**What was checked, and how.**

- **Versions, dates and jar sizes** come from Maven Central's `maven-metadata.xml` and `HEAD` requests on the artifacts (`repo1.maven.org`), read on 2026-12-12.
- **Android API levels** come from the SDK's own `platforms/android-36/data/api-versions.xml`. **Java APIs a library needs** were found by grepping its class files for the class names (`VarHandle`, `ClassValue`, `java/nio/file` …). Nothing was run on a phone or an emulator.
- **JMdict numbers** come from the EDRDG file of 2026-12-12 (`JMdict.gz`), parsed on desktop. The SQLite sizes and lookup times are from a throwaway Python build of that file (Apple M4 Pro); phone lookups will be slower but the index makes them O(log n).
- Yomu's minSdk is **26** (`app/build.gradle.kts:15`). Every compatibility call below is made against API 26.

## Short answer

1. **Tokenizer: Kuromoji (IPADIC), built from its `master` branch, not the Maven Central jar.** The released `com.atilika.kuromoji:kuromoji-ipadic:0.9.0` (2015) crashes on Android when loading its dictionary; the fix was merged in 2016 but never released. Kuromoji gives the katakana reading and the dictionary form of every token, is Java 7 bytecode, and needs no Android API above 26. **Lucene's Kuromoji (9.x and 10.x) does not run on minSdk 26**: Lucene 9 core uses `VarHandle` (API 33) and `ClassValue` (API 34), Lucene 10 is Java 21 bytecode on top of that. **Sudachi** runs on API 26 but its smallest dictionary is 115 MB.
2. **Dictionary: JMdict, English glosses, in a bundled or downloaded SQLite.** All 219,510 entries with readings and English senses make a 42 MB database (19 MB gzipped); the 30,203 "common" entries make 5.6 MB (2.6 MB gzipped). An indexed lookup took about 4 µs on desktop. JMdict is CC BY-SA 4.0; the app needs an acknowledgement on its own screen reached from a menu, not just a splash.
3. **JMdict has no Portuguese.** German (129k entries), Russian (70k), Hungarian, Dutch, Spanish (34k), French (15k), Swedish and Slovenian exist; English is the only complete one. Fall back to English for every other target language.
4. **Deinflection: the tokenizer's base form is enough for a first version**, plus a longest-match over consecutive tokens so multi-token expressions (`気になる`, `じゃない`) are found. A Yomitan-style deinflector is not needed while a tokenizer is in the loop.
5. **AnkiDroid: use the `AddContentApi` library from JitPack** (`com.github.ankidroid:Anki-Android:api-v1.1.0`, LGPL-3.0; not on Maven Central). It needs the runtime permission `com.ichi2.anki.permission.READ_WRITE_DATABASE` and `<queries><package android:name="com.ichi2.anki"/></queries>`. When AnkiDroid is missing or the permission is refused, fall back to a share intent, and always offer a **tab-separated text file** with Anki's `#separator:tab` / `#html:true` / `#notetype` / `#deck` headers.
6. **Yomitan: export saved words as a personal Yomitan dictionary zip** (`index.json` with `"format": 3`, plus `term_bank_1.json`). Yomitan has no word-list or known-words import; dictionaries are the only thing it imports apart from its own settings and database backups.
7. **Speech: platform `TextToSpeech`**, with `<queries><intent><action android:name="android.intent.action.TTS_SERVICE"/></intent></queries>`, checked per locale with `isLanguageAvailable` and `ACTION_INSTALL_TTS_DATA` when data is missing.
8. **Furigana: a custom `ReplacementSpan`.** `android.text.style` has no ruby span as of API 36.
9. **Chinese later**: CC-CEDICT (CC BY-SA 4.0, 125,576 entries, 4 MB gzipped) carries pinyin in every entry, so dictionary longest-match can stand in for a tokenizer. **Korean later**: no on-device analyzer that runs on API 26 is both maintained and small; Lucene Nori is out for the same reason as Lucene Kuromoji.

---

## 1. Japanese tokenizer

| | Kuromoji (atilika) | Lucene `analysis-kuromoji` | Sudachi |
|---|---|---|---|
| Latest release | 0.9.0, 2015-09-09; `master` is `1.0-SNAPSHOT`, last commit 2019-09-23 | 10.6.1 (2026-12-08); last 9.x is 9.12.3 | 0.8.2 (2026-09-18) |
| Licence | Apache-2.0 | Apache-2.0 | Apache-2.0 (code and SudachiDict) |
| Dictionary | Bundled per artifact (`-ipadic`, `-unidic`, `-jumandic`, `-naist-jdic`, `-unidic-kanaaccent`) | Bundled (IPADIC) | Separate download (small / core / full) |
| Size | `kuromoji-ipadic` jar 12.7 MB (33.5 MB unpacked) + `kuromoji-core` 99 KB | 4.5 MB jar (9.5 MB unpacked) + `lucene-core` 4.1–4.8 MB | 320 KB jar; `system.dic` small = 115 MB (42 MB compressed wheel), core wheel 77 MB compressed |
| Bytecode | Java 7 (class version 51) | 9.x: Java 11 (55); 10.x: Java 21 (65) | Java 8 (52) |
| Runs on API 26? | **Yes, from `master`** (see below) | **No** | Yes, with care |
| Reading / base form | `getReading()` katakana, `getBaseForm()` | `ReadingAttribute`, `BaseFormAttribute` | `readingForm()` katakana, `dictionaryForm()`, `normalizedForm()` |

Sources: [Maven metadata kuromoji-ipadic](https://repo1.maven.org/maven2/com/atilika/kuromoji/kuromoji-ipadic/maven-metadata.xml), [lucene-analysis-kuromoji](https://repo1.maven.org/maven2/org/apache/lucene/lucene-analysis-kuromoji/maven-metadata.xml), [sudachi](https://repo1.maven.org/maven2/com/worksap/nlp/sudachi/maven-metadata.xml), [atilika/kuromoji](https://github.com/atilika/kuromoji), [WorksApplications/Sudachi](https://github.com/WorksApplications/Sudachi), [SudachiDict](https://github.com/WorksApplications/SudachiDict) (README "Licenses"), [SudachiDict-small on PyPI](https://pypi.org/project/SudachiDict-small/), [Lucene 10.0 changes](https://lucene.apache.org/core/10_0_0/changes/Changes.html) ("Bump minimum required Java version to 21", GITHUB#12753).

### Kuromoji: the released jar is broken on Android

- [atilika/kuromoji#98](https://github.com/atilika/kuromoji/issues/98) and [#96](https://github.com/atilika/kuromoji/issues/96): `new Tokenizer()` from `0.9.0` throws `IllegalArgumentException: capacity < 0: -4` in `IntegerArrayIO.readArray`, because Android's NIO wrappers read ahead on the dictionary `InputStream` differently from a desktop JVM. A fix was merged to `master` and the issue closed on 2016-04-01; the maintainers suggested a 0.9.1 release that never came.
- So the dependency has to be **built from `master`** (vendored source, or a jar built once and checked in with its licence). `master` also switched the trie to an FST and requires Java 8.
- Timing from the same thread on a Nexus 5X: the first `Tokenizer` build plus tokenize took 2–3 s; reusing one instance brought it to 0–100 ms. **Build one tokenizer off the main thread and keep it.**
- Memory: the IPADIC resources are 33.5 MB unpacked and are read from Java resources into the heap. Expect a resident cost in the tens of MB while the tokenizer lives. Not measured on a phone; measure before shipping.
- IPADIC is the smallest dictionary and the one Lucene also chose. UniDic is more modern but larger.

### Lucene does not run on minSdk 26

Grepping `lucene-core-9.12.3.jar`:

- `org/apache/lucene/util/BitUtil` calls `MethodHandles.byteArrayViewVarHandle` → `VarHandle`, **API 33**.
- `AttributeSource` and `AttributeFactory$DefaultAttributeFactory` use `java.lang.ClassValue`, **API 34**. Every tokenizer goes through these.
- `VectorizationProvider` uses `StackWalker`, **API 34**.

Lucene 10 is Java 21 bytecode and replaces `ByteBufferIndexInput` with `MemorySegment`, which Android does not have. Core library desugaring does not supply any of these. Lucene is only usable if minSdk rises to 34, and even then unverified. (The thread on atilika#96 notes Lucene 4.7.2 as the last Lucene that worked on Android at that time.)

### Sudachi works but is heavy

- Java 8 bytecode, depends on `javax.json` 1.1.4 and `jdartsclone` 1.2.0.
- Uses `java.nio.file` (21 classes; available from API 26), lambdas (desugared by D8), and three reflective classes: plugins are named in the JSON settings and loaded by class name, so R8 needs keep rules for them.
- 0.8.2 changed the dictionary binary format; user dictionaries must be rebuilt against the exact system dictionary.
- Its gain over IPADIC is better segmentation of modern and compound words and a `normalizedForm()` that maps spelling variants. The cost, a 115 MB minimum dictionary, is too high for a phone feature.

### Other Kotlin options

- [wanasit/kotori](https://github.com/wanasit/kotori): Kotlin, MIT, bundles mecab-ipadic; last push 2020-08-30. Stale.
- [tokuhirom/momiji](https://github.com/tokuhirom/momiji): pure-Kotlin MeCab-compatible analyzer, `io.github.tokuhirom.momiji:momiji-core:0.0.2` (2024-07-31); **no licence file**, so not usable.

**Recommendation:** Kuromoji IPADIC from `master`, one long-lived instance on a background dispatcher, loaded lazily the first time learning mode opens.

---

## 2. JMdict

### Licence and attribution

- JMdict is under **CC BY-SA 4.0**, no restriction on commercial use; share-alike applies to the dictionary data and anything derived from it (the SQLite file), not to the app code ([EDRDG licence](https://www.edrdg.org/edrdg/licence.html)).
- What an app must do (same page):
  - Acknowledge the use and source of the files in documentation, publicity and the app's website.
  - Include or link the licence and documentation (links to the EDRDG site are allowed).
  - **On smartphones and tablets, on a separate screen reached from a menu**; a start-up or launch screen is not enough.
  - Software must have a procedure for regular dictionary updates. The monthly-update rule is for web servers; for an app it is "a procedure for regular updates", which a downloadable dictionary meets most easily.
- Sample wording for software ([EDRDG sample](https://www.edrdg.org/edrdg/sample.html), any reasonable variant is accepted): "This package uses the JMdict/EDICT and KANJIDIC dictionary files", followed by the statement that these files are the property of the Electronic Dictionary Research and Development Group and are used in conformance with the Group's licence, with links to https://www.edrdg.org/wiki/index.php/JMdict-EDICT_Dictionary_Project and the licence page.

### Sizes (EDRDG files of 2026-12-12)

| File | Uncompressed | gzip |
|---|---|---|
| `JMdict_e` (English only) | 63.5 MB | 10.6 MB |
| `JMdict` (all languages) | 120.9 MB | 22.3 MB |

Source: `HEAD` on `http://ftp.edrdg.org/pub/Nihongo/JMdict_e.gz` and `JMdict.gz`.

### Pre-processed JSON: jmdict-simplified

[scriptin/jmdict-simplified](https://github.com/scriptin/jmdict-simplified) publishes JSON builds weekly; latest `3.6.2+20261208010459` (2026-12-08), data under CC BY-SA 4.0. Zip sizes:

| Asset | Zip |
|---|---|
| `jmdict-eng` | 11.6 MB |
| `jmdict-eng-common` | 1.5 MB |
| `jmdict-all` | 25.2 MB |
| `jmdict-ger` / `-rus` / `-spa` / `-fre` | 7.0 / 3.9 / 1.5 / 0.65 MB |
| `jmdict-examples-eng` | 14.4 MB |

Its stable JSON shape and weekly cadence make it a good source for a build script that writes the SQLite file; parsing the XML directly is equally simple.

### Glosses per language (counted in `JMdict.gz`, 219,510 entries)

| Language | Entries with ≥1 gloss | Glosses |
|---|---|---|
| English | 219,510 (all) | 446,606 |
| German | 129,288 | 337,398 |
| Russian | 69,501 | 105,215 |
| Hungarian | 41,901 | 158,811 |
| Dutch | 41,849 | 273,331 |
| Spanish | 34,323 | 68,325 |
| French | 15,336 | 33,782 |
| Swedish | 14,518 | 17,390 |
| Slovenian | 8,777 | 21,674 |
| **Portuguese** | **0** | **0** |

Show the reader's language when the entry has it, else English. Entries in the common set are better covered in the smaller languages, but that was not counted.

### SQLite: measured

A minimal schema, `form(text, entry, is_kana)` with an index on `text`, plus `entry(id, readings, senses)` with English senses joined into one string:

| Subset | Entries | SQLite | gzip -9 |
|---|---|---|---|
| All entries | 219,510 | 42.0 MB | 19.2 MB |
| Common (`ke_pri` / `re_pri` present) | 30,203 | 5.6 MB | 2.6 MB |

An exact-match lookup by form averaged **0.004 ms** on desktop over 1,000 warm queries. On a phone expect well under a millisecond per lookup; a bubble's 10–20 tokens with longest-match probes stay in single-digit milliseconds. Adding part-of-speech and misc tags per sense will grow the full file by some MB; not measured.

### How to ship it

- **Bundle the common subset (≈2.6 MB compressed) in the APK**, so learning mode works offline at once.
- **Offer the full English dictionary (≈19 MB) as an optional download**, refreshed from a build script on a schedule. This also satisfies the EDRDG regular-update clause.
- Use the platform `SQLiteDatabase` opened read-only from a copied file; no ORM is needed for two queries.

---

## 3. Deinflection

- Kuromoji's IPADIC `getBaseForm()` returns the dictionary (終止形) form of each conjugating token: `食べ` + `なかっ` + `た` gives base `食べる` on the verb token, and the auxiliaries are separate tokens. JMdict is keyed by dictionary forms, so a lookup by base form finds the verb.
- What base form alone misses, and the fix:
  - **Multi-token entries** (`気になる`, `に関して`, `じゃない`, `しょうがない`): try the longest run of consecutive tokens first (surface forms joined, with the last token's base form), then shorter runs. This is what makes Yomitan feel right, without its rule tables.
  - **Reading choice**: the tokenizer's reading is in context (`今日` → `キョウ`). Convert katakana to hiragana and prefer the JMdict reading that matches; this also picks the right entry among homographs.
  - **Unknown words** (manga spellings, elongation `ー`, small kana like `ぁ`): Kuromoji returns `*` or null for reading and base form. Strip `ー`/`っ` runs and retry the surface form; otherwise show the token without a dictionary hit.
- Yomitan's deinflector works without a tokenizer: it tries each prefix of the text against a rule table (`ext/js/language/ja/japanese-transforms.js`, conditions `v1`, `v5`, `vk`, `vs`, `adj-i` …). It is the right tool when there is no tokenizer, and it is GPL-3.0, so its tables cannot be copied into an Apache-2.0 app anyway.

**Recommendation:** base form plus longest-match; revisit a deinflector only if testing finds misses.

---

## 4. AnkiDroid and Anki export

### The API library

- Coordinates: **`com.github.ankidroid:Anki-Android:api-v1.1.0` on JitPack** (repository `https://jitpack.io`). The tag `api-v1.1.0` points to a commit of 2020-12-20. The source tree now says `group = "com.ichi2.anki"`, `version = "2.0.0"`, but that version is not published: `repo1.maven.org/maven2/com/ichi2/anki/api/` returns 404. ([AnkiDroid API wiki](https://github.com/ankidroid/Anki-Android/wiki/AnkiDroid-API), [`api/build.gradle.kts`](https://github.com/ankidroid/Anki-Android/blob/main/api/build.gradle.kts))
- Licence: **LGPL-3.0** (`api/COPYING.LESSER`, and the POM block in `build.gradle.kts`). Linking an LGPL library from an Apache-2.0 app is allowed; the library must stay replaceable, which a normal Gradle dependency satisfies. Alternatively, skip the library and talk to AnkiDroid's `FlashCardsContract` content provider directly; it is a small surface.
- Permission: the library's manifest merges `<uses-permission android:name="com.ichi2.anki.permission.READ_WRITE_DATABASE"/>`. AnkiDroid declares it `protectionLevel="dangerous"`, so it is a **runtime permission** request on API 23+. If the reader installed Yomu before AnkiDroid, the permission does not exist at install time and the API throws `SecurityException` (AnkiDroid calls this the "install order bug" in its Javadoc); request it again at the moment of use.
- Android 11+ package visibility:
  ```xml
  <queries>
      <package android:name="com.ichi2.anki" />
  </queries>
  ```
- Detection: `AddContentApi.getAnkiDroidPackageName(context)` returns `null` when no compatible AnkiDroid is installed.
- Adding content (methods in [`AddContentApi.kt`](https://github.com/ankidroid/Anki-Android/blob/main/api/src/main/java/com/ichi2/anki/api/AddContentApi.kt)):
  - `addNewDeck(name): Long?`, `deckList` / `getDeckName(did)`
  - `addNewBasicModel(name)`, `addNewBasic2Model(name)` or `addNewCustomModel(...)` (own fields and card templates), `getModelList(minNumFields)`, `getFieldList(modelId)`; store the model id and look it up by name on later runs.
  - `addNote(modelId, deckId, fields, tags)`, `addNotes(...)` for batches (the wiki says it is much faster than looping), `findDuplicateNotes(mid, key)` to skip words already sent.
- Fallback without the permission or the API: a plain share intent, which AnkiDroid's note editor receives (subject = front, text = back):
  ```kotlin
  ShareCompat.IntentBuilder(context).setType("text/plain")
      .setSubject("日の出").setText("sunrise").intent
  ```
  The older `CREATE_FLASHCARD` intent with `SOURCE_TEXT` / `TARGET_TEXT` extras is deprecated since AnkiDroid 2.5. Sending to an explicit app needs no `<queries>` entry; querying whether AnkiDroid is installed does.

### Text file for Anki desktop (and AnkiDroid's importer)

From the [Anki manual, Importing text files](https://docs.ankiweb.net/importing/text-files.html), headers need Anki 2.1.54+, one `#key:value` per line at the top of a UTF-8 file:

- `#separator:` Comma, Semicolon, Tab, Space, Pipe, Colon, or the literal character
- `#html:true|false`
- `#tags:` space-separated, added to every note
- `#columns:` column names, using the separator
- `#notetype:` and `#deck:` by name or id
- `#notetype column:`, `#deck column:`, `#tags column:`, `#guid column:` column numbers

Fields containing the separator or a newline are wrapped in double quotes, with inner quotes doubled; with `#html:true`, use `<br>` for line breaks and escape `<`, `>`, `&`. Example of a minimal export:

```text
#separator:tab
#html:true
#notetype:Basic
#deck:Yomu
#tags:yomu
#columns:Front	Back
食べる	たべる<br>to eat<br><i>もう食べた？</i>
```

`Basic` exists in every Anki profile; a custom note type with separate Word / Reading / Meaning / Sentence fields would need the reader to create it first, so the export should default to `Basic` and put reading, meanings and sentence on the back. A `#guid column` with a stable id (for example the saved word's id) lets a re-import update instead of duplicating.

**Recommendation:** AnkiDroid API when installed and permitted; share intent when not; the TSV file always available from the saved-words screen.

---

## 5. Yomitan

### What Yomitan imports

- Dictionaries: a zip with `index.json` and any of `term_bank_N.json`, `term_meta_bank_N.json`, `kanji_bank_N.json`, `kanji_meta_bank_N.json`, `tag_bank_N.json`, plus media files. Schemas in [`ext/data/schemas/`](https://github.com/yomidevs/yomitan/tree/master/ext/data/schemas) (latest release 26.11.25.0, 2026-11-26; Yomitan is GPL-3.0).
- Its own settings file and a full dictionary-collection database export. Nothing else.
- **No word-list or known-words import.** A request to colour words by known/unknown ([yomidevs/yomitan#1578](https://github.com/yomidevs/yomitan/issues/1578)) was closed as not planned; a maintainer noted lookup statistics had been vetoed before. Yomitan's notion of "already known" is its Anki integration (it can mark words that already have a card).

### `index.json` (from `dictionary-index-schema.json`)

Required: `title`, `revision`. Use `format` 3. Optional and worth setting: `author`, `description`, `attribution`, `sourceLanguage`, `targetLanguage`, `sequenced`, `url`.

```json
{
  "title": "Yomu saved words",
  "revision": "2026-12-12T10:00:00Z",
  "format": 3,
  "author": "Exported from Yomu",
  "description": "Words saved while reading.",
  "attribution": "Meanings from JMdict (EDRDG), CC BY-SA 4.0.",
  "sourceLanguage": "ja",
  "targetLanguage": "en"
}
```

Keep the `title` fixed and change `revision` on each export, so a reader replaces the old import instead of collecting copies (whether Yomitan blocks a duplicate title on import was not checked).

### `term_bank_1.json` (from `dictionary-term-bank-v3-schema.json`)

An array of 8-element arrays:

| # | Field | Type |
|---|---|---|
| 0 | term | string |
| 1 | reading (`""` if same as term) | string |
| 2 | definition tags, space-separated | string or null |
| 3 | deinflection rule ids (`v1`, `v5`, `vs`, `vk`, `adj-i`; `""` for uninflected words) | string |
| 4 | popularity score | number |
| 5 | definitions | array of string, `{"type":"text"}`, `{"type":"structured-content"}` or `{"type":"image"}` |
| 6 | sequence number | integer |
| 7 | term tags, space-separated | string |

Minimal entry with plain strings:

```json
[
  ["食べる", "たべる", "v1", "v1", 0, ["to eat"], 1, "yomu"]
]
```

With the sentence the word was met in, using structured content (allowed tags include `span`, `div`, `ol`, `ul`, `li`, `ruby`, `rt`, `rp`, `br`, `table`, `details`, `summary`):

```json
[
  ["食べる", "たべる", "v1", "v1", 0, [
    {"type": "structured-content", "content": [
      {"tag": "ul", "content": [
        {"tag": "li", "content": "to eat"},
        {"tag": "li", "content": "to live on"}
      ]},
      {"tag": "div", "content": "もう食べた？"},
      {"tag": "div", "content": "Did you already eat?"}
    ]}
  ], 1, "yomu"]
]
```

Field 3 must hold the JMdict part-of-speech mapped to Yomitan's condition names, or `""`; the wrong value makes Yomitan reject or mis-deinflect the entry. JMdict's `v1`, `v5*`, `vk`, `vs*`, `adj-i` map directly (`v5k` → `v5` and so on).

**Recommendation:** export a personal dictionary zip with fixed title, new revision per export, one term per saved word, meanings as a list and the original sentence plus its translation as extra lines. Because the meanings come from JMdict, the zip is CC BY-SA 4.0 and carries the EDRDG attribution in `attribution`.

---

## 6. Text-to-speech

From the [`TextToSpeech`](https://developer.android.com/reference/android/speech/tts/TextToSpeech) and [`TextToSpeech.Engine`](https://developer.android.com/reference/android/speech/tts/TextToSpeech.Engine) references:

- Apps targeting Android 11+ that use TTS should declare:
  ```xml
  <queries>
      <intent>
          <action android:name="android.intent.action.TTS_SERVICE" />
      </intent>
  </queries>
  ```
- `isLanguageAvailable(Locale)` and `setLanguage(Locale)` return:
  - `LANG_COUNTRY_VAR_AVAILABLE` = 2
  - `LANG_COUNTRY_AVAILABLE` = 1
  - `LANG_AVAILABLE` = 0
  - `LANG_MISSING_DATA` = −1
  - `LANG_NOT_SUPPORTED` = −2

  Treat ≥ 0 as usable.
- On `LANG_MISSING_DATA`, start `TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA` (`"android.speech.tts.engine.INSTALL_TTS_DATA"`). The install can be declined or interrupted, so re-check afterwards (`ACTION_CHECK_TTS_DATA` returns `EXTRA_AVAILABLE_VOICES` / `EXTRA_UNAVAILABLE_VOICES`, or simply call `isLanguageAvailable` again).
- From API 21, prefer `getVoices()` and pick a voice with `!isNetworkConnectionRequired()` and without the `KEY_FEATURE_NOT_INSTALLED` (`"notInstalled"`) feature, for offline playback.
- **Not verified here:** whether Speech Services by Google ships Japanese, Korean and Mandarin voices on every device or downloads them on first use. Google does not publish a language list for the Android engine on a page I could reach. Check at runtime; hide the speaker button when the result is `LANG_NOT_SUPPORTED`. Devices without Google services (some Huawei, some custom ROMs) may have no CJK engine at all.
- Pass the token's surface form; the engine reads kanji with its own reading, which can differ from the tokenizer's. Passing the hiragana reading instead avoids a wrong reading of an isolated word; which sounds better was not tested.

---

## 7. Furigana in Views

- `android.text.style` (API 36) has no ruby or furigana span; the full class list was checked on the [package summary](https://developer.android.com/reference/android/text/style/package-summary). `LineBreakConfigSpan` and `NoWritingToolsSpan` are the recent additions; neither helps.
- The usual approach, a custom `ReplacementSpan` over each base-text run:
  - `getSize()` returns `max(baseWidth, rubyWidth)` and grows `fm.ascent` / `fm.top` by the ruby text height so the line makes room.
  - `draw()` draws the base text at `x`, centred in that width, and the ruby text with a smaller `Paint` (about 50% size) above the base glyphs.
  - Set a `LineHeightSpan` or extra line spacing so lines without ruby keep the same rhythm.
- Limits of the span approach: a `ReplacementSpan` run cannot break across lines, which is fine for single words; only add ruby to kanji runs (split okurigana off: `食べる` → ruby `た` over `食`) so the span stays short.
- For the word popup (one word at a time), skip spans: put the reading in a small `TextView` above the word.

---

## 8. Chinese and Korean, for a later step

**Chinese**

- Dictionary: [CC-CEDICT](https://www.mdbg.net/chinese/dictionary?page=cc-cedict), CC BY-SA 4.0. File of 2026-12-12: 125,576 entries, 9.9 MB text, 4.0 MB gzipped. Each line has traditional, simplified, pinyin with tone numbers and English glosses, so **pinyin comes from the dictionary**; no pinyin library is needed for dictionary words.
- Segmentation: forward longest-match against CC-CEDICT headwords is the common reader approach and needs no extra library. If that proves weak:
  - `com.hankcs:hanlp:portable-1.8.6` (2024-12-29, Apache-2.0, 8.0 MB jar)
  - `com.huaban:jieba-analysis:1.0.2` (2015, Apache-2.0, 2.2 MB)

  Both are older Java and would need the same API-level check as above.
- Single-character pinyin fallback: `com.belerweb:pinyin4j:2.5.1` (2016, 324 KB).

**Korean**

- Lucene Nori (mecab-ko-dic, 7.8 MB jar) has the same API 33/34 problem as Lucene Kuromoji.
- [KOMORAN](https://github.com/shin285/KOMORAN) (Apache-2.0, JitPack, last release 3.3.9 in 2020) is the main pure-Java analyzer; it was not tested here.
- A Korean–English dictionary under an open licence comparable to JMdict was not researched; it is the main open question.
- Korean needs morphological analysis more than Japanese does (particles and endings fuse onto stems), so longest-match against a dictionary alone will under-perform.

---

## Recommendations

1. Vendor Kuromoji IPADIC from `atilika/kuromoji` `master` (Apache-2.0); keep one tokenizer instance; measure heap and first-load time on the emulator before building UI on top.
2. Build a JMdict-to-SQLite script; bundle the common subset (≈2.6 MB), offer the full English set (≈19 MB) as a download; show other JMdict languages when present, English otherwise.
3. Add an EDRDG acknowledgement screen reachable from the menu (with the CC-CEDICT one later).
4. Look up by base form with longest-match over consecutive tokens; no deinflector for now.
5. Anki: JitPack `api-v1.1.0` with runtime permission and `<queries>`; share-intent fallback; TSV export with Anki headers always available.
6. Yomitan: export a format-3 dictionary zip; carry reading, meanings, sentence and translation; set `attribution`.
7. TTS: platform engine, per-locale check, install prompt, offline voice preferred.
8. Furigana: a `ReplacementSpan`; reading above the word in the popup.
9. Keep the tokenizer and dictionary behind a per-language interface so Chinese (CC-CEDICT longest-match) can follow; Korean waits for a dictionary decision.
