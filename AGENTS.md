# AGENTS.md

## Project
Android app that generates, edits, styles, and burns in captions for videos in Bengali, Hindi, English, and mixed speech. Owned by RenderLeaf Studio. The owner develops and tests from a phone only.

## Product direction
- **Fully offline** caption editor. No cloud transcription, API keys, accounts, ads, or analytics.
- The **only** permitted network activity is optional one-time on-device model download. Local model file import must also work.
- All downloaded/imported model files and native libraries (`sherpa-onnx`) must be pinned with **SHA-256**.
- Inspired by feature ideas only; do not copy any competitor's branding, UI, or templates.

## Design direction
- Follow [DESIGN.md](DESIGN.md): premium, minimal, clear hierarchy, one interactive accent colour (Action Blue `#0066cc` / `#2997ff`).
- Apple-inspired **only**, with Android navigation behaviour. **No SF Pro and no SF Symbols.**
- Get mockup approval in chat before building the editor UI.

## Roadmap
### V1
1. Import a video and transcribe offline (`sherpa-onnx` + IndicConformer `bn`/`hi` + NeMo FastConformer `en`) with pause-preserving word timestamps.
2. Word-level editor: edit word text and timing, split and merge lines, undo and redo, autosave surviving app restarts.
3. Shared renderer with versioned JSON templates + Kotlin animators.
   - **Presets tab** (separate from Style): full grid of all **11 presets** with live animated previews and categories (**Soft Fade, Lift, Bounce, Pulse, Flicker Type, Neon Flicker, Focus Rise, Typewriter, Spread, Scatter Up, Zoom Ramp**). First 3 delivered initially, remaining 8 after phone test.
   - User presets: **save as my preset**, **duplicate**, and **delete**.
   - Scope toggle: apply to **all lines** or **one line**.
4. **Style & Edit tab** (separate from Presets):
   - **Effects** (separate from animation, combinable): outline, shadow, glow, background box, gradient fill, active-word highlight, karaoke fill.
   - **Animation**: choose **In**, **Out**, and **Active-word** separately.
   - **Editing controls**: animation duration, delay, stagger, easing, intensity, direction; effect colour, size, opacity, blur; font, size, colour, position, custom font import; **reset to default**.
5. Export MP4 (source resolution/fps/audio, plus 720p and 1080p options, progress, cancel, partial file cleanup) and UTF-8 SRT.
6. Third-party licences screen in the app.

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
- `sherpa-onnx` for offline on-device transcription
- Gradle Kotlin DSL with a version catalog
- `minSdk = 26`, `compileSdk = 36`, `targetSdk = 36`
- Do not use FFmpegKit (retired)

## Structure
- `ui/` screens and components
- `domain/` models and use cases, no Android UI imports
- `transcription/` `Transcriber` interface and offline provider(s)
- `render/` caption drawing and animators, shared by preview and export
- `templates/` template schema and loader
- `assets/templates/` versioned JSON templates

## Captions & animation
- Preview and export must share one renderer and give the same result for the same timestamp.
- Draw text with Android's text layout APIs. Never split Bengali or Hindi text by `Char`.
- **Bengali and Hindi**: animate by word or line only. Never split letters or add letter spacing. For Spread, animate word spacing.
- **English**: may animate by letter.
- Short words must stay readable: shorten the animation, not the word's time.
- Normalize Assamese `ৰ` (`U+09F0`) to Bengali `র` (`U+09B0`) for `bn` only.
- Sizes and positions are relative to the video frame, never fixed pixels.
- Default to 2 lines at most, inside safe margins for 9:16 and 16:9.
- Bundle only fonts whose licence allows it, and include the licence files.
- Never commit or ship `.ffx` files or third-party preset pack names.

## Security and privacy
- Never commit keystores, passwords, or secrets.
- Never log transcripts.

## Code standards
- Small, focused files and functions.
- No heavy work on the main thread.
- Handle errors clearly: model missing, corrupt model (SHA-256 mismatch), no network (model download only), unsupported video, no audio track, low storage, long video, unsupported codec, rotation, app backgrounding.
- User-facing strings go in `strings.xml`.
- Ask before adding a dependency.

## Workflow
1. One small PR per milestone: transcription, design, editor, renderer with 3 presets, export, remaining presets, hardening.
2. Add unit tests for timing, line breaking, template parsing, and animator values.
3. Run `./gradlew lintDebug testDebugUnitTest assembleDebug` before opening/updating a PR.
4. In every PR, state what changed, what was tested, what was not tested, and known problems.
5. Never push app code directly to `main`, merge, or force-push. Wait for the owner to merge.

## CI and releases
- GitHub Actions builds and tests every pull request without signing secrets.
- A version tag (`v*`) or `workflow_dispatch` builds a signed APK, verifies it with `apksigner verify`, and publishes it to GitHub Releases.
- Signing values come from GitHub Secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Never generate a new keystore or print secrets.
- Increase `versionCode` with every release.

## Definition of done
- Build, lint, and tests pass.
- Bengali, Hindi, and English captions (including juktakkhor) render correctly in preview and export frames.
- Audio stays in sync.
- Anything untested is listed honestly in the PR.
