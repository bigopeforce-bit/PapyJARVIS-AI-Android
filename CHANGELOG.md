# Changelog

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
