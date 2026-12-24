# LeafCaption

Android app (Kotlin, Jetpack Compose, Material 3, Media3) for generating, editing, styling, and burning in animated captions for Hindi, Bengali, English, and mixed-speech videos.

Owned by RenderLeaf Studio.

## V1 Scope
1. Import a video
2. Extract compressed mono audio and transcribe with word-level timestamps (Groq `whisper-large-v3` behind a `Transcriber` interface)
3. Edit words and timing
4. Apply an animated caption template and preview it
5. Export the video with burned-in captions using Media3 Transformer

## Building
```bash
./gradlew lintDebug testDebugUnitTest assembleDebug
```

Requires JDK 17+ and Android SDK 36 (`compileSdk = 36`, `targetSdk = 36`, `minSdk = 26`).

## Releases & Signing
CI runs on every pull request without signing secrets.
Signed release APKs are built by `.github/workflows/release.yml` on `v*` tags or manual `workflow_dispatch`, verified with `apksigner verify`, and published to GitHub Releases.

Required GitHub Actions secrets:
- `KEYSTORE_BASE64`
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`

API keys are never committed to the repository. Users enter their own Groq API key inside the app, encrypted with an Android Keystore key.

## Workflow
See [AGENTS.md](AGENTS.md).
