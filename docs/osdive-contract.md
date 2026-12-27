# OsDive contract: DeskDive desktop ↔ Android

OsDive is one product with two shells today: the DeskDive Rust core on desktop
(Linux/macOS/Windows) and a native Kotlin Android app in `android/` (based on
musedive-android, Apache-2.0). They are **not yet one shared core**: there is no
JNI/UniFFI bridge from Android into the Rust core. This document is the contract
both sides are converging on, and an honest capability report for Android.

## Action mapping

| DeskDive desktop concept | Android (`PhoneActions`, core module) | Command surface |
| --- | --- | --- |
| Observe screen (screenshot + element tree) | `snapshot()` (accessibility text tree) + `screenshot()` | `phone.screen`, `camera.capture` |
| Click / tap | `tap(x, y, kind, target)` (click action or gesture) | `phone.tap` |
| Swipe / scroll | `swipe(...)`, `scroll(forward)` | `phone.swipe`, plan `SCROLL` |
| Type text | `setText` / `paste` / `imeCommit` on the focused field | `phone.type`, plan `TYPE` |
| Open app | `launcherApps()` + `launch(app)` | `phone.open`, plan `OPEN` |
| Back / Home / system keys | `global(GlobalAction)` | `phone.back`, `phone.home`, `phone.key` |
| Multi-step plan with verification | `PlanExecutor` (TAP/SEE/TYPE/OPEN/HOME/BACK/SCROLL/WAIT/ENTER) | `phone.run` |

All Android commands pass through `PhoneDispatcher` (one at a time, owner
pause/blocked-app policy) and `RiskGate` before anything touches the screen.

## Android capability report

- minSdk 26, targetSdk/compileSdk 36, native Kotlin + Compose.
- Needs the owner to enable the **accessibility service** (reading screen text,
  tap/swipe/type) and **overlay** permission (cursor/companion). Password fields
  are never read.
- BYO-key AI providers (owner's own key, stored AES-256-GCM in Android
  Keystore, editable model/endpoint, connection test in-app): DeepSeek,
  OpenAI/Codex, OpenCode/OpenRouter, Claude (Anthropic), Gemini, Qwen
  (DashScope), Ollama (local, loopback HTTP only), Custom OpenAI-compatible.
  Remote endpoints must be HTTPS; cleartext is loopback-only.
- Distribution for now: debug APK from GitHub Actions for owner testing.
  `applicationId` is still `gg.neighbor.musedive`; renaming it breaks
  pairing/update, so it happens last, before any public release.

## Mode HP Saja (phone-only, BYO key, no computer)

For owners with no laptop/PC, the Android app runs the whole agent loop on
the phone: Home → **Mode HP Saja** → type a command → Jalankan. No pairing,
no Mac/Windows. Each step (max 15, Stop anytime) reads the accessibility
text tree, sends the command + active package + visible screen texts +
step history to the selected BYO-key provider (`ProviderClient` with a
system prompt), parses exactly one JSON action back
(`tap`/`type`/`open`/`swipe`/`back`/`home`/`done`/`ask`), passes it through
`RiskGate`, and executes it via the same `PhoneActions` the pairing link
uses. On start the phone goes Home first; reopening OsDive shows the live
step log and Stop. If the selected provider has no saved key (Ollama
excepted), the screen says so and routes to Provider AI instead of failing
mid-run. Provider/parse errors stop the loop honestly; there is no blind
retry.

Limits, honestly:

- Text only: no screenshot is sent to the provider, and taps are by visible
  text, so icon-only buttons without labels can be missed. The model must
  support plain chat and follow the one-JSON-action format.
- Risky actions are still held by `RiskGate` (below): payment apps,
  PIN/OTP/password, and payment/destructive targets stop the loop and the
  owner does that step manually.
- Screen texts and the command leave the phone only to the provider
  endpoint the owner selected, with the owner's own key.

### Always-on cursor, floating Q&A panel, full voice

One tap on Home → **Mode HP Saja** turns both extras on together: the
cursor appears, the Q&A panel opens as a popup right away, and Panggil
"Dive" starts listening, so the owner just speaks or types. Missing
permissions are asked in order (draw-over-other-apps via Settings, then
microphone + notifications) and a refusal never blocks the rest: overlay
refused still starts voice, microphone refused still shows cursor + panel.
With no provider key saved the panel still opens, with a warning and a
Provider AI button instead of failing silently. The toggles on the Mode HP
Saja screen remain the way to turn each extra off; leaving the screen does
not stop the services. Both extras are still default off until that tap:

- **Kursor OsDive selalu tampil**: a small draggable cursor overlay (draw-
  over-other-apps permission, asked honestly) that rests snapped to a screen
  edge. Tapping it opens a floating panel — not full-screen — with text
  input, mic (id-ID), **Tanya** (chat with the selected provider, answer
  shown and spoken by Indonesian TTS, phone never moves) and **Jalankan**
  (PhoneAgent + RiskGate). While a command runs the panel hides so it never
  covers the tap target or enters the model's screen snapshot; it reopens
  with the final log. Android blocks overlays over some banking/secure
  screens; that is the system's call.
- **Panggil "Dive" full voice**: with the wake toggle on, "Dive,
  &lt;question&gt;" is answered by chat + TTS without touching the phone,
  "Dive, &lt;action verb…&gt;" runs PhoneAgent + RiskGate and speaks the
  outcome, unclear intent is asked back ("Itu pertanyaan atau perintah?")
  instead of guessed, and "Dive, berhenti" stops speech/command. Intent is
  classified by pure first-word rules, no extra provider call. While TTS
  speaks, recognizer results are gated to the stop phrase only so OsDive
  does not hear itself. STT/TTS depend on the phone's speech services and
  usually internet; the always-listening mic costs battery.

## Confirm gate and payment/secret stop (`RiskGate`)

- **BLOCK** — never executed, owner does it by hand:
  - any action (or screen read) while a payment app is visible, and opening a
    payment app: PayPay, DANA, OVO, Gojek/GoPay, Shopee/ShopeePay, Tokopedia,
    BRImo, BCA mobile, Livin' by Mandiri. Leaving a payment app (Back/Home/
    opening another app) stays allowed. The accessibility service also stops
    itself when a payment window appears (`PaymentStop`).
  - secrets: PIN/OTP/password/kata sandi/kode verifikasi as the tap target or
    anywhere on screen, and typing into a password field.
- **CONFIRM** — not executed, waits for the owner's manual confirmation:
  payment targets (bayar/pembayaran/transfer/top up/checkout/pay/payment) and
  destructive targets (hapus akun/delete account) in ordinary apps. There is
  deliberately no agent-supplied "confirmed" flag; a real confirm UI is future
  work, until then the owner confirms by doing the step manually.
- Everything else is allowed. Plans stop with reason `riskGate` on the same
  rules.

Known limits: classification is keyword-based on visible text, so a secret
screen with none of those words (e.g. a bare numeric PIN pad) can slip the text
check — the payment-app package block and password-field block are the hard
layers. A login screen mentioning "password" blocks taps anywhere on it; that
over-blocking is intentional.

## Not yet true (do not promise)

- No Rust core bridge (JNI/UniFFI) on Android; desktop and Android share
  concepts and this contract, not code.
- iOS, Wayland and ChromeOS are **not** supported/promised yet. Desktop is
  Linux/macOS/Windows via DeskDive; Android is the Kotlin app above.
- No public release signing/Play Store build yet.
