# Yomu

Manga, manhwa and manhua translation for Android, on the device by default. A page is captured when the reader taps the floating button, or once the screen settles on a new page in [[auto mode]]; its speech bubbles are detected and read on the phone, and the text is translated there too, unless the reader points Yomu at their own server.

## Language

### Models

**Curated model**:
A model Yomu selects, hosts a download URL for, and supports. The only kind of model allowed in the detection and OCR slots, and the shipped default in the translation slot.
_Avoid_: bundled model, official model, default model

**Custom model**:
A GGUF the user supplies from their own storage for the translation slot, alongside its curated default. Permitted but explicitly unsupported, and labelled as such wherever its output appears.
_Avoid_: sideloaded model, user model, BYO model, third-party model

**Deliverable**:
One model at one quantization — the unit the curated catalog lists, gates on device fit, and downloads. Two quantizations of the same model are two deliverables, each with its own size, checksum and licence.
_Avoid_: model variant, build, quant entry, artefact

**Experimental deliverable**:
A curated [[deliverable]] added on desk research and not yet confirmed on the reference phone, shown with an Experimental tag so the reader knows Yomu has not tested it. A temporary state with three exits — confirmed, switched to per-line, or removed (ADR-0017); the default is never experimental.
_Avoid_: beta model, preview model, untested model

**Fit budget**:
The RAM a [[deliverable]] must fit inside to be offered on a given device: its file size, a fixed resident-overhead estimate and its KV cache at the reader's context size, against a share of the device's total memory. Estimated from measurement, never from parsing a file Yomu has not downloaded. The UI calls the reader's share "Memory budget".
_Avoid_: RAM gate, memory limit, device tier

**Fit grade**:
How well a [[deliverable]] fits this phone: Comfortable, Tight or Won't fit. Comfortable leaves room for a second copy of its weights inside the [[fit budget]], capped at the shipped 60%; Tight fits the budget but not that; Won't fit does not fit at all (ADR-0026).
_Avoid_: fit tier, fit level, device tier

**Ladder**:
The short, hand-picked list of [[rung|rungs]] Yomu may recommend from, ordered by the memory each needs. A curated judgment, not a measured ranking (ADR-0026).
_Avoid_: model ranking, tier list, device tier

**Language label**:
English only or Multilingual, shown beside a [[deliverable]]'s size and [[speed label]] so a reader knows before downloading whether it can translate into their [[target language]]. Multilingual means documentation from the model's maker — its card, release notes, technical report or the maker's published language list — names every target language Yomu offers. Anything less is English only, and readers' impressions never count. The same maker-named-list rule governs which [[source language|source languages]] a deliverable is eligible to read.
_Avoid_: language tier, language support level

**Model family**:
The set of deliverables that are the same model at different quantizations. Grouped only so device fit can offer the largest one that fits; a family is never itself selectable.
_Avoid_: quant matrix, model group, variant set

**Recommended model**:
The [[deliverable]] Yomu suggests for this phone: the highest [[rung]] whose [[fit grade]] is Comfortable at default settings and that can write the reader's [[target language]], or the lowest rung when none is. Setup preselects it and the picker badges it "Recommended for this phone"; it is not the curated default, which stays the same on every phone.
_Avoid_: suggested model, best model, default model

**Rung**:
One [[deliverable]] on the [[ladder]], admitted after an emulator check at the smallest RAM it will be recommended for. Never an [[experimental deliverable]].
_Avoid_: step, level, tier

**Speed label**:
Fast, Medium or Slow, read off a [[deliverable]]'s download size alone (Fast up to 1.5 GB, Medium up to 3.5 GB, Slow above it), so the picker warns a reader how slow a model will feel before gigabytes are downloaded. The same thresholds on every device; how much RAM a deliverable needs is the [[fit budget]], a separate question.
_Avoid_: performance tier, speed rating, device tier

**Translation slot**:
The selected component that accepts one geometry-free page and owns every model-specific translation decision. Exactly one [[translator]] fills it at a time; there is no non-LLM translator (ADR-0016).
_Avoid_: translation bridge, selected engine wrapper, translation engine

**Translator**:
One way to fill the [[translation slot]]. The reader chooses which one translates their pages; the [[on-device translator]] is the default and the fallback when the chosen one can't run.
_Avoid_: engine, backend, provider

**On-device translator**:
The [[translator]] that runs the selected LLM [[deliverable]] on the phone. Always present, and the only one until the reader sets up a [[network translator]].
_Avoid_: local model, offline translator, llama translator

**Network translator**:
The [[translator]] that sends the page's text to an OpenAI-compatible server the reader chose: a machine they run, or a hosted API they have a key for. Opt-in, and shown to the reader as "Your server" (ADR-0023).
_Avoid_: cloud translator, remote model, network model, provider

### Translation context

**Name glossary**:
The reader's own list of [[glossary entry|glossary entries]], one for every page and every series, so a name comes out the same on every page. An empty glossary changes nothing, and its switch pauses it without touching the entries.
_Avoid_: dictionary, term base, translation memory

**Glossary entry**:
A [[source language]] *term* and the *rendering* that replaces it in a bubble's source text before the page is translated. One rendering per entry, written by the reader in the language they read, and used as written whatever the [[target language]].
_Avoid_: glossary rule, substitution, mapping

**Panel**:
A group of bubbles inferred to belong to the same comic frame. Used to order bubbles and to mark grouping inside the page prompt — never to split a page into multiple model calls.
_Avoid_: conversation block, chunk, frame

**Session context** (withdrawn):
The previous page's source/translation pairs, carried into the next page's prompt so pronouns, names, and register stay consistent across a reading session. ADR-0013 withdrew it on measurement — the production-shaped payload overflowed the prompt cap on 4 of 17 pages and no arm showed a quality gain — and the plumbing is deleted, not dormant. The term is kept here because the ADRs that decided and undid it still use it; nothing in the code does.
_Avoid_: history, memory, conversation history

### Reading

**Auto mode**:
A reading mode the reader switches on in which the page the screen settles on is captured and translated with no tap. It reacts only to what is on screen, and never to a page it already started.
_Avoid_: auto-translate, continuous mode, hands-free mode

**Page recall**:
Showing an already translated page again, instantly, when the reader captures the same page in the same overlay session with the same [[translator]], [[deliverable]], server model (for the [[network translator]]), [[source language]], [[target language]] and every other setting that shapes the result. Keyed on a fingerprint of the captured frame, with the status bar and the floating button left out, never on source lines.
_Avoid_: page cache, translation cache, page memory

**Page report**:
One page's evidence for a bug report: its capture, each bubble's OCR text, the model's raw reply, the translator, model and settings used, and per-stage timings. A page from the [[network translator]] names the server's model, never its address. It leaves the phone only through the share sheet, when the reader sends it.
_Avoid_: bug bundle, diagnostics dump, crash report

**Recent**:
The translated pages Yomu keeps on the phone and lists on Home.
_Avoid_: history, saved translations

**Region**:
Part of the screen the reader boxes from the reading panel, so only what is inside it is translated, as a page of its own. Where nothing is detected in the box, the box is read as one bubble. On the screen of the last page, translated with the same settings, it adds to that page. The box then stays, framed in paper with an "×" beside it: every later page, tapped or turned in auto mode, reads only it, until the reader lets it go with the "×" or from the reading panel, or the screen turns. A double-tap on the floating button, or the reading panel, opens the box to move and resize it; each box drawn says so on the status line until the reader first opens one.
_Avoid_: crop, selection, capture region, area

**Source language**:
The language of the comic being read: Japanese (the default), Korean, or Chinese. Always chosen explicitly — never guessed — and the single source of truth for the OCR reader, script filter, reading direction and translation prompt.
_Avoid_: input language, origin language, comic language

**Target language**:
The language the reader reads translations in. English is the default and the only target an English-only [[deliverable]] can produce.
_Avoid_: output language, destination language, locale

**Time to first bubble**:
How long a page takes from being handed to the pipeline until its first bubble's translation is ready to draw; capture time is excluded. Report-only, like every speed number (ADR-0015).
_Avoid_: latency, TTFB, first-token time

### Learning

**Learning mode**:
A switch in Settings, off by default, that turns the bubble card of a Japanese page into a study aid: furigana over the original, a tap on a word for its reading and meanings, and a way to save it. Works without the [[translator]] (ADR-0028).
_Avoid_: study mode, learner mode, dictionary mode

**Word breakdown**:
A bubble's original text split into words, each with its reading, dictionary form and JMdict senses. Made on the phone by the tokenizer and the bundled dictionary, never by the LLM.
_Avoid_: parse, analysis, tokenization (in UI and issues)

**Saved word**:
A word the reader saved from the bubble card, kept with its reading, the meanings shown and the bubble's text as its sentence, and exported to Anki or Yomitan from the Saved words screen.
_Avoid_: flashcard, vocabulary item, bookmark

**Card action**:
One button the bubble card draws, such as copy, add a name or read aloud, which says whether it applies to the bubble and what it does.
_Avoid_: card button, bubble menu item

## Visual system

**Chrome**:
The app's own managed screens — Home and Settings — rendered in Compose. The surface the paper-mâché visual system governs.
_Avoid_: main UI, app screens, the app

**Overlay control**:
An interactive element drawn over live manga to operate translation — floating button, reading panel, status toast. Governed by the paper-mâché visual system, but its legibility over arbitrary artwork is a constraint, not a cosmetic choice.
_Avoid_: overlay UI, HUD, widget

**Typeset bubble**:
The translated text laid into a bubble over the live page, coloured for legibility against the artwork underneath (today dark ink on a light fill). Outside the visual system: its appearance answers to readability, never to the paper aesthetic.
_Avoid_: translation overlay, rendered bubble, text box

**Paper surface**:
A visual layer in the [[chrome]] evoking cut or layered paper through warm colour, shape, border and offset shadow — never a photographic paper texture. The building block of the paper-mâché language.
_Avoid_: card, panel, texture
