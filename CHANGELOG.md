# Changelog

## v8.14.0
- Added `SavedPlaces`: named places (work, gym), distance/ETA, arrival/departure rules (`save work here`, `when I arrive at work, silence phone`).
- Added `CustomPhrases`: user-defined phrase -> command aliases (`when I say 'I'm home', run good morning`), resolved before the built-in command chain.
- Added `Habits` with daily check-in and streaks, plus missed-habit nudges.
- Added `HealthLog`: water counting, medication reminders with `taken` confirmation/adherence, weight log.
- Added `MoneyLog`: manual expenses by category with daily/weekly summaries (no bank access).
- Added `AppTimeLimits`: per-app daily limits and screen-time reports via Usage Access, with once-a-day over-limit alerts.
- Added `SmartHomeGroups`: `turn off all lights`, `turn off everything`, and named Home Assistant scenes.
- Added `PermissionAudit`: readable reports of which apps hold mic/location/camera/contacts/calendar access.
- Added `WeeklyReview`: digest of journal, habits, spending, screen time, with optional AI summary.
- Added `VoiceCamera`: voice photo/selfie capture, document-to-PDF scan, and QR/barcode read-aloud.
- Fixed missing `FindMyPhone$FindPhoneActivity` manifest registration from v8.13.0.

## v8.3.0
- **AndroDive Engine** (Android-native Skydive / DeskDive autonomous control):
  - Persistent `su` / In-App ADB shell pipe (`AndroDiveEngine.fastExec`) for low-latency input dispatch.
  - Hybrid Vision + UI-Tree screen capture with real-time `ms` latency tracking and automatic Live HUD exclusion.
  - Mandatory `Confirm action?` safety gate (`AndroDiveEngine.requestHumanConfirm`) for destructive actions, unbypassable by AI or MCP.
  - Instant `STOP` emergency abort on the Live Action HUD.
  - **System Doctor & Latency Bench** (`RUN ANDRODIVE DOCTOR & BENCH`) in Settings.
  - **Local MCP JSON-RPC Server** (`127.0.0.1:8765`, `AndroDiveMcpServer`) exposing `doctor`, `capture`, `tap`, `swipe`, `type`, `key`, and `stop` tools.

## v8.2.0
- Added AES-256-GCM encrypted secondary DEX vault (`VaultLoader` + `InMemoryDexClassLoader`) triggered via 7 rapid taps on the Settings header.
- Updated `build.sh` with automated secondary DEX compilation and encryption (`EncryptVault`).

## v8.1.0
- Added Multi-Provider AI Neural Core router supporting Free Unlimited AI, Google Gemini, OpenAI ChatGPT, Anthropic Claude, xAI Grok, DeepSeek, Alibaba Qwen, Groq, OpenRouter, and custom OpenAI-compatible endpoints.
- Added per-provider API key and model persistence, quick preset chips, auto-fallback to Free Unlimited AI, and connection testing.

## v8.0.0
- Added pure-Java In-App Wireless ADB TCP client (`AdbBridge`) for non-rooted devices (`uid=2000` shell access without external helper apps).
- Added Privilege & Execution Engine switcher (`Auto`, `Root Only`, `Non-Root In-App ADB`) and setup wizard.
- Fixed Google Neural Voice Gallery selection to automatically activate local system TTS and remove the 12-voice cap.
