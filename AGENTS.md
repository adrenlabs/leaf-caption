# AGENTS.md

## Project
Android app that generates, edits and styles captions for videos in Hindi, Bengali, English and mixed speech. Owned by RenderLeaf Studio. The owner develops and tests from a phone only.

## Product reference
Inspired by feature ideas from Kalakar (kalakar.io), redesigned as a **fully offline** app. Do not copy its branding, UI, or templates.

## Roadmap
### V1
1. Import a video and transcribe (Hindi, Bengali, English, mixed speech) with word-level timestamps.
2. Word-level editor (edit words and timing).
3. 5 original animated caption templates.
4. Style controls (font, colour, size, position).
5. Custom font import.
6. MP4 (burned-in captions via Media3 Transformer) and SRT export.

### Later
- Roman-script Hindi/Bengali transliteration
- Batch export
- Noise cleanup
- Transparent export

Anything outside V1 is out of scope unless the owner asks for it.

## Tech stack
- Kotlin, Jetpack Compose, Material 3
- MVVM with unidirectional data flow, coroutines and Flow
- Media3 (ExoPlayer for preview, Transformer for export)
- Gradle Kotlin DSL with a version catalog
- minSdk 26; latest stable targetSdk
- Do not use FFmpegKit (retired)

## Structure
- `ui/` screens and components
- `domain/` models and use cases, no Android UI imports
- `transcription/` `Transcriber` interface and one class per provider
- `render/` caption drawing, shared by preview and export
- `templates/` template schema and loader
- `assets/templates/` JSON templates

## Captions
- Preview and export must use the same drawing code.
- Draw text with Android's text layout APIs. Never split Bengali or Hindi text by `Char`.
- Animate by word or line, not by letter.
- Templates are versioned JSON: font, size, colours, stroke, shadow, position, animation.
- Sizes and positions are relative to the video frame, never fixed pixels.
- Default to 2 lines at most, inside safe margins for 9:16 and 16:9.
- Bundle only fonts whose licence allows it, and include the licence files.

## Security and privacy
- **Fully offline app**: no Groq, no cloud transcription, no API keys, and no audio ever leaves the device.
- The only permitted network activity is optional one-time on-device model download (users can also import local model files).
- Never commit keystores, passwords, or secrets.
- Never log transcripts.

## Code standards
- Small, focused files and functions.
- No work on the main thread that can block it.
- Handle errors with a clear message: model missing, model download/import failed, no network (only when downloading models), unsupported video, no audio track, low storage, transcription failed.
- User-facing strings go in `strings.xml`.
- Ask before adding a dependency.

## Workflow
1. Show a short plan and wait for approval.
2. One feature per branch and pull request.
3. Add unit tests for timing, line breaking and template parsing.
4. Run `./gradlew lintDebug testDebugUnitTest assembleDebug` before opening the PR.
5. In the PR, state what changed, what was tested and how to check it on a phone.
6. Never push directly to `main`, merge, or force-push.

## CI and releases
- GitHub Actions builds and tests every pull request without signing secrets.
- A version tag (`v*`) builds a signed APK and publishes it to GitHub Releases.
- Signing values come from GitHub Secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
- Increase `versionCode` with every release.

## Definition of done
- Build, lint and tests pass.
- Bengali, Hindi and English captions render correctly in preview and export.
- Audio stays in sync.
- Anything untested is listed honestly in the PR.

## Do not
- Rewrite unrelated code.
- Delete or weaken tests to make a build pass.
- Claim something works without running it.
