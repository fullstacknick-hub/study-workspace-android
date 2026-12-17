# Study Workspace (Android)

A study workspace for university students on Android phones and tablets, in which every AI
output links back to the student's own material. This repository holds the **thin slice**:
one chapter walked through the whole learning loop before the app is widened.

**Read → mark confusing → help ladder → teach-back → delayed re-test with help off**

## What is in the slice

| Area | Where | Status |
| --- | --- | --- |
| Shared data model (source, anchor, passage, card, glossary entry, session record) | `core/model` | Done |
| Mastery rules, every transition with a reason shown to the student | `core/mastery` | Done, tested |
| Help ladder: hint, pointer, one step, full; one level per request, logged | `core/help` | Done, tested |
| Re-test scheduling with FSRS ([java-fsrs](https://github.com/open-spaced-repetition/java-fsrs), MIT), two-day floor | `core/schedule` | Done, tested |
| Model layer: any OpenAI-compatible provider, task routing, capability flags | `core/llm` | Done, tested |
| Three model tasks with fixed JSON output, app-side checks, one retry, honest failure | `core/llm/Tasks.kt` | Translate, help, grade teach-back |
| Keyword search (BM25; CJK character pairs) | `core/search` | Done, tested |
| Evaluation set and runner | `core/eval`, `core/src/main/resources/eval` | 4 starter cases per task |
| Android app: Study, Library, Reader (phone + tablet two-pane), Card, Settings | `app` | Compiles; not yet run on a device |
| Demo mode with canned answers, labelled on every screen | `app/data/StudyModel.kt` | Done |

Not in the slice yet: file import and OCR, meaning-based search, bundled reading fonts and the
font test, glossary editing, projects, sync. See the execution plan for the order.

## Build

Requirements: JDK 17+, Android SDK with `platforms;android-37.2`.

```bash
./gradlew :core:test           # pure Kotlin, no Android SDK needed
./gradlew :app:assembleDebug   # needs ANDROID_HOME or sdk.dir in local.properties
```

`:app` is only included when an Android SDK is configured, so `:core` builds anywhere.

## Run the evaluation set against a model

```bash
EVAL_API_KEY=... ./gradlew :core:run --args="--base-url https://opencode.ai/inference/go --model <model-id>"
```

A feature is switched on for a model only when its task passes the threshold (default 90%).
Confirm the chat path in your provider's console and pass `--chat-path` if it differs from
`/v1/chat/completions`.

## Design rules this code follows

- Every AI answer is in an outlined container with an "AI" text label and the model's name.
- The student's own source is shown before any model text.
- The app never changes a mastery state silently, and the student can dispute and override.
- Arithmetic, search ranking and scheduling are done by code, never by the model.
- API keys are encrypted with the Android Keystore and never logged or exported.
- The fallback colour scheme is seeded from teal `#1F6A66`, not Material's default purple.

The sample chapter in `app/data/SampleCourse.kt` was written for this prototype and assumes an
English-to-Chinese language pair; replace it once the course and language pair are confirmed.
