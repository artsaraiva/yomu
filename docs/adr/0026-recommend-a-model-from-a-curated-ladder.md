# Yomu recommends a model for the phone from a curated ladder

**Status:** accepted, 2026-12-03. Decides [#589](https://github.com/artsaraiva/yomu/issues/589), recording the decisions of spec [#588](https://github.com/artsaraiva/yomu/issues/588). Supersedes in part [ADR-0017](0017-experimental-curated-tier.md): its rejection of a "Recommended for this phone" badge, and "any automatic selection by device" in its out-of-scope list.

The translator picker lists 20 models in one flat list. Only three are not Experimental, and nothing says which one to pick. The fit gate ([#79](https://github.com/artsaraiva/yomu/issues/79)) answers yes or no about memory, so everything that passes looks equally safe, right up to the line. On the reference S23, the models lmkd killed while loading ([#319](https://github.com/artsaraiva/yomu/issues/319), [#291](https://github.com/artsaraiva/yomu/issues/291), [#293](https://github.com/artsaraiva/yomu/issues/293), [#295](https://github.com/artsaraiva/yomu/issues/295)) all passed it and showed "Fits this phone". The Memory budget slider goes up to 90%, which unlocks more models that crash. When one does, nothing notices, and the next page loads the same model again.

No reader has reported a crash; the evidence is the owner's S23 checks. But a reader who doesn't know local models can't judge 20 options, and a first launch that crashes on the model they picked is the first impression Yomu leaves.

So Yomu grades every translation model by how well it fits this phone, recommends one from a short, hand-picked ladder, preselects it in setup, warns before a switch to a model that may close Yomu, and offers a smaller one after a crash. Seven rules follow.

## A fit grade replaces the yes-or-no gate

Every translation deliverable grades **Comfortable**, **Tight** or **Won't fit** on this phone.

- **Comfortable:** what it needs (weights, the 800 MiB resident overhead and its KV cache at the context size) plus a second copy of its weights fits within `totalMem` × min(budget %, 60).
- **Tight:** it fits the reader's budget (`canRunOnDevice`), but is not Comfortable.
- **Won't fit:** it does not fit the reader's budget.

The Comfortable line is the repack rule from #319. llama.cpp's repacked copy of the weights is memory lmkd counts against Yomu, so Yomu repacks only when a second copy fits. Comfortable and the repack decision read one function, so the two can't drift apart. On the S23 (6.91 GiB `totalMem`) that rule grades as Tight exactly the models lmkd killed.

The line is capped at 60%, the shipped budget. Raising the Memory budget shows more models, but the S23 kills that set the line don't move with the slider, so a model that fits only because the budget is above 60% is always Tight. Above 60%, the slider's caption warns that larger models may close Yomu.

The default stays exempt from the gate (ADR-0017), so it is always pickable, but it is graded honestly: Comfortable or Tight, never Won't fit. On a 3.5 GiB phone it is Tight.

RAM is the only signal. lmkd kills for memory, and `totalMem` is the number the gate already reads. CPU, SoC, Android's performance class and an on-device speed test play no part.

The picker shows the grades as "Fits this phone", "Tight fit: may close Yomu" and "Needs more memory", the last one disabled.

## The ladder is a curated judgment, not a ranking

The **ladder** is an ordered list of catalog ids, lowest memory first, that Yomu may recommend from. Each entry is a **rung**. It starts as Qwen2.5 1.5B alone. Qwen3.5 0.8B joins below it as the floor if it passes its check ([#592](https://github.com/artsaraiva/yomu/issues/592)).

- At most three rungs.
- No rung is Experimental. Experimental means Yomu hasn't run the model on a phone, and Yomu doesn't recommend what it hasn't run.
- Rungs are ordered by the memory they need, not by quality.

ADR-0017 rejected a "Recommended for this phone" badge because it would invent a ranking Yomu does not have. That is still true. The quality eval is retired ([#228](https://github.com/artsaraiva/yomu/issues/228), [ADR-0015](0015-quality-belongs-to-the-model.md)), and no phone check since has produced a ranking. What changed is the cost of saying nothing: the catalog grew to 20 models, and the yes-or-no gate called models that crash the S23 safe.

So the ladder is the owner's judgment, and this ADR says so. "Recommended for this phone" means the model was checked at this phone's memory and its output read by the owner. It does not mean the best model for this phone. A rung earns its place by the check below, and nothing ranks the rungs against each other except the memory they need.

The device-tier enum ADR-0017 rejected stays rejected. Yomu never sorts phones into classes. It grades each rung against the phone's own `totalMem`, and the recommendation follows from those grades.

## A rung joins by an emulator check at its smallest phone

A rung's check runs `scripts/page-report.py` on the same 5 pages, on an AVD whose RAM matches the smallest phone the rung will be recommended for. It passes when:

- nothing gets killed;
- every page finishes inside the timeout;
- page time is at most 2× the default's on the same AVD, compared as a ratio, since emulator milliseconds are not phone numbers;
- the owner has read the output, and it reads as a translation.

Qwen2.5 1.5B joins on its [ADR-0010](0010-qwen-default-cat-demoted-to-floor.md) record, the S23 run of [#72](https://github.com/artsaraiva/yomu/issues/72), without a new check.

The 2× bar is applied by a person admitting a rung. It is not a CI gate, and the speed benchmark stays report-only under ADR-0015. Nobody has checked whether the emulator's low-memory killer behaves like a phone's, so each rung check records that caveat.

## The recommended model is the highest Comfortable rung

The **recommended model** is the highest rung that grades Comfortable and can write the reader's target language. If no rung is Comfortable, it is the lowest rung.

It is worked out at default Performance settings (default threads, default context and the 60% budget), whatever the reader has set. That keeps it stable while the reader moves the sliders, and it is exactly what "Use recommended for this phone" applies.

A phone whose memory Yomu can't read keeps [#298](https://github.com/artsaraiva/yomu/issues/298)'s rule: only the default is pickable, and it is the recommended model.

The recommended model is not the default. The default stays Qwen2.5 1.5B under ADR-0010: the one model exempt from the gate, and the one a phone Yomu can't measure gets. The two differ on a phone where the default grades Tight and a lower rung grades Comfortable.

## Setup preselects it, and Settings can return to it

Setup preselects the recommended model for the translation slot instead of the fixed default, and shows its download size on the Translator row. The language offer ([#338](https://github.com/artsaraiva/yomu/issues/338)) offers the recommended model instead of the default.

"Use recommended for this phone" sits at the top of the translator picker. It was also on the Translator settings row until [#631](https://github.com/artsaraiva/yomu/issues/631) left it in one place. It first shows what will change, listing only the parts that do, for example "Switches to <model> (<size> download) and resets Performance to defaults". Confirming picks the model through the existing pending mechanism, so the current model keeps translating until the new one has downloaded, and resets threads, context and Memory budget. It deletes nothing, and it leaves sampling, target language and the server translator alone. A reader already on the recommended model with default Performance sees "You're using the recommended setup" instead.

This is the automatic selection by device that ADR-0017 put out of scope, and only this much of it: Yomu chooses by device once, in setup, before the reader has chosen anything. After that it never changes a reader's model without their tap. Existing installs keep their model, with no popup.

## Yomu warns before a Tight model and offers a smaller rung after a crash

Picking a Tight model asks first. ADR-0017's Slow confirmation becomes one "Before you switch" dialog that lists every reason that applies (Slow, Tight, or both) and fires on every switch to such a model, downloaded or not. Cancelling keeps the current selection.

The crash net notices when a model closed Yomu:

- A marker holding the model id is written just before the phone translation model starts loading, and cleared when the first page translates or the load fails cleanly. A marker still there at the next launch means that model crashed Yomu. This works on every API level.
- On API 30+, a low-memory exit (`REASON_LOW_MEMORY` from `getHistoricalProcessExitReasons`) recorded while a phone translation model was loaded also counts, at any point in the session. Below API 30 only crashes while loading are caught, because a marker held for the whole session would also fire on a force-stop.

The prompt is a card on Home, and a dialog when the reader taps Start reading (on Home or in setup) before screen-capture consent, if it is still unanswered. It offers the highest rung that needs less memory than the model that crashed: usually the recommended model, or the rung below it when the recommended model was the one that crashed. If no rung is smaller, it says what happened and offers nothing to switch to. Accepting picks through the pending mechanism and downloads if needed. Declining keeps the model, and the prompt returns only after another crash.

Nothing switches automatically. One crash says the model needed more memory than was free that time, not that it can never run, and the reader picked it.

## Small phones are warned, never blocked

When even the recommended model grades Tight (under about 3 GiB once Qwen3.5 0.8B is the floor), setup's kit step, where the models download, says "This phone has little memory. Yomu may close while translating." and lets the reader go on. There is no block and no minimum RAM on a store listing. The grade is a cautious estimate, a fixed overhead under a 60% line, and a reader who wants to try should be able to.

## Considered Options

- **Keep the yes-or-no gate and recommend nothing (ADR-0017).** Rejected. It labelled the models lmkd killed on the S23 "Fits this phone", and it leaves a reader who doesn't know local models to choose among 20.
- **Recommend the largest model that fits.** Rejected. Size is not quality, most large entries are Experimental, and every 4B-class model took 37–109 s a page on the S23 against about 15 s for the default.
- **Wait for a measured ranking.** Rejected. ADR-0015 retired the eval and nothing replaces it, so waiting means never recommending.
- **Sort phones into tiers and map each tier to a model.** Rejected, as in ADR-0017. It invents phone classes Yomu has no data for, and grading each rung against the phone's own memory needs no table.
- **Grade on CPU, SoC, performance class or an on-device speed test.** Not done. The crashes are memory kills.
- **Switch to a smaller rung automatically after a crash.** Rejected, for the reason above.
- **Block phones where even the floor rung is Tight.** Rejected, for the reason above.

## Consequences

**ADR-0017 is revised in part.** Its rejection of a "Recommended for this phone" badge and its out-of-scope "any automatic selection by device" no longer hold. Its device-tier enum stays rejected, and its Slow confirmation becomes the "Before you switch" dialog. The rest stands, including the Experimental tier and its three exits.

**ADR-0010's default does not move.** If Qwen3.5 0.8B becomes the floor rung, ADR-0010's naming of CAT-Translate-0.8b as the low-storage floor gets its own revised-in-part note in #592. CAT-Translate 0.8B is not the floor candidate: on the S23 it refused about a third of bubbles ([#78](https://github.com/artsaraiva/yomu/issues/78), #72).

**The picker shows the ladder first.** A reader sees the rungs plus their current and pending model, with the recommended one pinned first under a "Recommended for this phone" badge. A "Show all models" toggle, off by default and remembered once on, reveals the rest ([#593](https://github.com/artsaraiva/yomu/issues/593)). Experimental and Uncensored entries are one toggle away instead of in the default list. Reading-model slots are unchanged.

**The upper rung is now Index-Translate 2B.** In [#793](https://github.com/artsaraiva/yomu/issues/793), a Galaxy S23 reading trial favored Index for coherent page dialogue. Accuracy against the Japanese source remains unverified. The [five-page trial](https://github.com/artsaraiva/yomu/issues/468#issuecomment-8202195572) still found errors with names, idioms and speakers. Index supports all current source and target languages. The existing Comfortable check recommends it from about 5.42 GiB of reported RAM at default settings. Below that, Qwen2.5 1.5B and Qwen3.5 0.8B remain available in descending memory order. Qwen2.5 stays the fallback when memory is unknown, and an installation already using it keeps working without another download. The separate investigation of models for 12 GB phones is tracked in [#596](https://github.com/artsaraiva/yomu/issues/596).

**Out of scope.** Fit grades for the detection and OCR models, a recommendation for the server translator, [#320](https://github.com/artsaraiva/yomu/issues/320)'s low-memory loading setting, catching mid-session crashes below API 30, and changing the default.
