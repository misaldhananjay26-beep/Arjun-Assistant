# Arjun Assistant

**A free, open-source voice agent for Android — say it, Arjun does it.**
No subscription. No ChatGPT Pro. No server. Your phone, your voice, your control.

Made by **Dhananjay Misal** · Arjuna Enterprises · Jalna, Maharashtra, India

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
![Platform](https://img.shields.io/badge/Android-11%2B-green)
![Kotlin](https://img.shields.io/badge/Kotlin-100%25-blueviolet)
![Dependencies](https://img.shields.io/badge/dependencies-zero-brightgreen)

> **If this project helps or inspires you, star the repo** — it helps a
> young builder from Jalna reach more people.

## What it does

Tap the mic (or say **"Hey Arjun"**) and speak in English, Hinglish or Hindi:

- **Open & search instantly** — "Open Gmail", "YouTube kholo",
  "Open YouTube and search tech news"
- **Control any app** — "Click on Settings", "Click first",
  "Scroll down", "Type hello", "Screenshot lo"
- **Browser** — "New tab", "Incognito tab kholo", "Close tab"
- **Daily life** — timer, alarm, notes, expense tracker
  ("Kharcha 200 chai"), habit streak, water tracker, task list
- **Study** — Pomodoro, formula revision, tables, calculator,
  percent/GST/discount/EMI/BMI
- **Phone** — torch, volume, brightness, focus mode, find-my-phone
- **Teach it your commands** — "Yaad rakho jab main bolu study time
  to pomodoro lagao"
- **Floating glass orb** over other apps — drag anywhere, tap to
  interrupt, long-press to stop
- **Optional cloud brain** — your own free Gemini/Groq/OpenRouter key,
  encrypted on-device

## Why it's fast

```
voice -> on-device recognizer -> FastPath (local, instant)
                               -> OfflineBrain (local actions)
                               -> CloudBrain (only if open-ended)
```

Direct commands never wait for a model. The accessibility tree is
read before screenshots, so clicks land on real buttons.

## Safety by design

- **Never enters passwords, OTPs or UPI PINs**; password fields unread
- Confirmation before payment / send / delete
- No server; API keys encrypted on your device

## Setup (2 minutes)

1. Install the APK or build from source
2. Open the app, follow the **SETUP card**: Microphone, Overlay,
   **Arjun Controls** (Accessibility; iQOO/vivo: App info -> menu ->
   Allow restricted settings first), Autostart + Battery unrestricted
3. Tap the mic: **"Open YouTube"**

## Troubleshooting

- **"App not installed" when updating:** builds from V29 onward use a
  new signing key, so Android cannot install them over an older build.
  Uninstall the old app once, then install the new APK; later updates
  install over the top again. Uninstalling removes app data, so redo
  the SETUP card permissions and re-enter your optional cloud API key.
- **Accessibility toggle greyed out (iQOO/vivo and some OEMs):** open
  App info -> menu -> **Allow restricted settings**, then enable
  **Arjun Controls** again.
- **Arjun stops listening in the background:** set Battery to
  **Unrestricted** and allow **Autostart** for the app, then reopen it
  and tap the mic once to restart the voice session.
- **A command is heard but nothing happens:** open the in-app
  Diagnostics screen and check microphone, overlay and accessibility
  status there before reinstalling — most failures are a permission
  that an OEM battery saver switched off.

## Build

JDK 17, Android SDK 34, Gradle 8.7. Zero third-party dependencies.

```bash
cd android && gradle assembleRelease
```

## Architecture

| File | Role |
|---|---|
| `FastPath.kt` | Instant local grammar (EN/Hinglish/Hindi) |
| `OfflineBrain.kt` | Local action planner |
| `CloudBrain.kt` | Optional BYO-key cloud, batched actions |
| `SessionService.kt` | Voice session, recognizer, overlay orb |
| `ArjunaControlsService.kt` | Accessibility tap/scroll/type |
| `Normalize.kt` | Devanagari to Roman command bridge |
| `Diag.kt` | On-device diagnostics |

Roadmap: [docs/ADVANCED-ROADMAP.md](docs/ADVANCED-ROADMAP.md)

## Contributing

New commands in your language, OEM fixes and accessibility help are
welcome — see [CONTRIBUTING.md](CONTRIBUTING.md).

## License

MIT — [LICENSE](LICENSE). Built with pride in India.
