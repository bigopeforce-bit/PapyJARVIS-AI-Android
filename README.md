# PapyJARVIS-Al-Android

An Iron Man-inspired AI assistant built natively in pure Java for Android (API 26–35). Designed to work on both **rooted** (`su`) and **non-rooted** devices (via an in-app Wireless ADB shell bridge), featuring the **AndroDive** autonomous screen-control engine, multi-provider LLM routing, bilingual English + Bengali voice synthesis, and a lightweight 149 KB APK footprint.

> **Note:** No API keys are bundled in this repository. You can use the built-in **Free Unlimited AI** mode immediately without any key, or plug in your own keys for Gemini, ChatGPT, Claude, Grok, DeepSeek, Qwen, Groq, or OpenRouter inside **Settings**.

---

## Screenshots

| Main HUD & Arc Reactor | AI Neural Core & Providers | Voice & Neural Gallery |
| :---: | :---: | :---: |
| ![Main HUD](docs/screenshots/01-hud.jpg) | ![AI Neural Core](docs/screenshots/02-neural-core.jpg) | ![Voice Engine](docs/screenshots/03-voice-engine.jpg) |

| Cloud Voice & Wake Word | Floating Orb, Voice Unlock & Maintenance | AndroDive Engine & Doctor |
| :---: | :---: | :---: |
| ![Wake Word](docs/screenshots/04-voice-wake.jpg) | ![Security & Maintenance](docs/screenshots/05-security-maintenance.jpg) | ![AndroDive Engine](docs/screenshots/06-androdive-engine.jpg) |

---

## Core Capabilities

### 1. Multi-Provider AI Neural Core
Switch between top-tier LLM providers at any time without losing your saved keys or conversation context (`GeminiBrain.java`):

| Provider | Default Model | Notes |
| :--- | :--- | :--- |
| **Free Unlimited AI** | `openai` / `deepseek` / `qwen` | Zero API key required; works out of the box |
| **Google Gemini** | `gemini-3.5-flash-lite` | Native `generateContent` with automatic fallback ladder |
| **OpenAI (ChatGPT)** | `gpt-4o-mini` | Supports `gpt-4o`, `o3-mini`, and custom models |
| **Anthropic (Claude)** | `claude-3-7-sonnet-latest` | Native `/v1/messages` API |
| **xAI (Grok)** | `grok-3-mini` | `grok-3`, `grok-2-vision-1212` |
| **DeepSeek** | `deepseek-chat` | `deepseek-chat`, `deepseek-reasoner` |
| **Alibaba Qwen** | `qwen-plus` | `qwen-max`, `qwen-turbo` |
| **Groq** | `llama-3.3-70b-versatile` | Ultra-low-latency inference |
| **OpenRouter** | `deepseek/deepseek-chat-v3-0324:free` | Access free and paid models via one key |
| **Custom Endpoint** | `llama3.2` | Point to Ollama, LM Studio, or any OpenAI-compatible server |

Includes **Auto-Fallback to Free Unlimited AI** if a keyed provider hits rate limits or returns an error, plus a one-tap **Test AI Connection** button in Settings.

### 2. Root & Non-Root Execution Engine (`RootShell` + `AdbBridge`)
- **Auto Mode:** Uses `su` (`uid=0`) on rooted devices and automatically falls back to the built-in **In-App Wireless ADB Bridge** (`uid=2000`) on non-rooted devices.
- **Pure-Java In-App ADB Client:** Generates and persists an RSA-2048 keypair locally (`AdbBridge.java`) and connects to `127.0.0.1:<port>` over TCP without requiring Termux, PC, or external virtual-root apps.
- **System Control:** App launching, contacts lookup, notification reading, flashlight toggle, memory boost (`am kill-all` / cache drop), and a **Root Safety Shield** that prompts before running destructive commands.

### 3. AndroDive Engine (Skydive-Style Autonomous Android Control)
Desktop Skydive / DeskDive-style autonomous screen control is now built natively into PapyJARVIS-Al-Android as **AndroDive** (`AndroDiveEngine.java`, `AndroDiveMcpServer.java`, `ScreenAgent.java`):
- **Persistent Fast Shell Pipe:** Reuses an active `su` session (or routes via `AdbBridge` on non-root) for low-latency `tap`, `long_press`, `swipe`, `type`, and `keyevent` dispatch.
- **Hybrid Vision + UI Tree Capture:** Combines `uiautomator` node trees with compressed live JPEG frames sent to Vision-capable models (Gemini, GPT-4o, Claude, Grok, OpenRouter, Custom).
- **Live HUD & Capture Exclusion:** Displays live step progress and latency (`ms`), hides the overlay during capture so the AI never confuses its own HUD with the target app, and supports instant emergency **STOP**.
- **Destructive Action Safety Gate (`Confirm action?`):** Automatically pauses before risky actions (`Delete`, `Uninstall`, `Pay`, `Reset`, `Format`, `Send money`, or dangerous shell commands) and requires explicit human **CONFIRM** / **CANCEL** — unbypassable by AI or MCP.
- **System Doctor & Bench:** One-tap diagnostic in Settings (`RUN ANDRODIVE DOCTOR & BENCH`) measuring privilege status, permissions, shell pipe latency, capture latency, and UI dump speed in `ms`.
- **Local MCP Server (`127.0.0.1:8765`):** Optional JSON-RPC 2.0 server exposing `androdive_doctor`, `androdive_capture`, `androdive_tap`, `androdive_swipe`, `androdive_type`, `androdive_key`, and `androdive_stop` for external coding agents.

### 4. Voice & Audio System (English + বাংলা)
- **Unlimited Free TTS:** Natural English & Bengali playback with selectable male/original pitch profiles (`0.78x` Deep Male, `0.86x` Crisp Male, `1.0x` Natural).
- **Gemini Cloud TTS:** Optional studio voices (`Charon`, `Orus`, `Fenrir`, `Puck`, `Kore`).
- **Google Neural Voice Gallery:** Preview (`▶`) and activate (`USE`) any installed HD/Offline English or Bengali system voice.
- **Floating Orb & Wake Word:** Draggable system overlay orb (`tap` to listen, `double-tap` for Quick-Command Box / Flashlight / HUD, `long-press` for quick text input) plus configurable wake-word modes.
- **Voice Unlock:** Wake and unlock the device with a custom passphrase and PIN.

### 5. Live Telemetry, Memory & Encrypted Vault
- Real-time CPU frequency, RAM usage, and battery temperature cards alongside an interactive 6-node **Arc Reactor** visualizer (`ArcReactorView.java`).
- Persistent long-term memory (`PapyJarvisMemory.java`), web search & live weather (`WebTools.java`), and scheduled reminders (`ReminderReceiver.java`).
- Secondary AES-256-GCM encrypted DEX vault (`VaultLoader.java` + `InMemoryDexClassLoader`).

---

## Project Structure

```text
PapyJARVIS-Al-Android/
├── AndroidManifest.xml
├── build.sh                        # Zero-Gradle build script (aapt2 + javac + d8 + apksigner)
├── res/                            # App icons & XML resources
├── docs/screenshots/               # UI showcase images
├── src/com/papyjarvis/al/
│   ├── MainActivity.java           # Cyberpunk HUD, telemetry, chat & Arc Reactor
│   ├── SettingsActivity.java       # Multi-provider, ADB wizard, voice & security settings
│   ├── PapyJarvisService.java          # Foreground service, Floating Orb, wake word & TTS
│   ├── GeminiBrain.java            # Multi-provider LLM router & tool parser
│   ├── GeminiTts.java              # Unlimited Free, Cloud & Local TTS pipeline
│   ├── AdbBridge.java              # Pure-Java ADB TCP client (127.0.0.1:<port>)
│   ├── AndroDiveEngine.java        # Persistent shell, Vision planner, Confirm gate & Doctor/Bench
│   ├── AndroDiveMcpServer.java     # Local MCP JSON-RPC server (127.0.0.1:8765)
│   ├── RootShell.java              # Unified su / ADB command executor & telemetry
│   ├── ScreenAgent.java            # Autonomous multi-step UI automation loop
│   ├── ScreenVision.java           # Screen capture & vision helper
│   ├── WebTools.java               # Weather & web search tools
│   ├── PapyJarvisMemory.java           # Persistent long-term memory store
│   ├── PapyJarvisPrefs.java            # SharedPreferences wrapper
│   ├── ReminderReceiver.java       # AlarmManager reminder receiver
│   ├── ArcReactorView.java         # Custom Canvas Arc Reactor visualizer
│   └── VaultLoader.java            # In-memory AES-GCM DEX loader
├── vault_src/                      # Secondary DEX source (compiled & encrypted at build time)
└── tools/                          # Build-time AES-256-GCM vault encryptor
```

---

## Building from Source

This project intentionally avoids Gradle overhead and builds directly in ~5 seconds using the Android SDK build tools (`aapt2`, `javac` 17, `d8`, `zipalign`, `apksigner`).

1. Set the SDK and keystore paths in `build.sh`:
   ```bash
   SDK="/path/to/android-sdk/platforms/android-35/android.jar"
   KEYSTORE="/path/to/your.keystore"
   ```
2. Run the build script:
   ```bash
   bash build.sh
   ```
3. Output APK will be generated at `build/PapyJARVIS-Al-Android.apk`.

---

## Author & License

- **Author:** [nemesismr008](https://github.com/nemesismr008)
- **License:** [MIT License](LICENSE)
