# OsDive for Android

Android companion for OsDive, based on the Apache-2.0
[musedive-android](https://github.com/notef-neighbor/musedive-android) accessibility
engine (see LICENSE/NOTICE/THIRD_PARTY_NOTICES.md): reads on-screen text and
taps, swipes, types, and opens apps through an Android accessibility service.

## Providers (BYO API key, same families as desktop)

Presets live in `app/src/main/kotlin/gg/neighbor/musedive/provider/Providers.kt`:
DeepSeek, OpenAI/Codex, OpenCode/OpenRouter, Claude (Anthropic), Gemini,
Qwen (DashScope), local Ollama (no key), and any custom OpenAI-compatible
endpoint. Coding-agent CLIs (Claude Code, Codex, OpenCode, Cursor, Antigravity,
Copilot) connect to the desktop build over MCP; on Android the same accounts
are used through their HTTP APIs with your own key.

## Build

JDK 17 + Android SDK platform 36:

```sh
./gradlew testDebugUnitTest assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`. CI builds it on every
push touching `android/` (`.github/workflows/android.yml`).
