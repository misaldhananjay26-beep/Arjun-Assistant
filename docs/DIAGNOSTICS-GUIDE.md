# Diagnostics guide

"Not working" cannot be fixed. A good diagnostics report can. This
guide explains what to capture when Arjun Assistant misbehaves, so a
bug can be reproduced instead of guessed at.

## The four things every report needs

1. **The exact command** you spoke, word for word.
2. **What the caption showed** — this separates a hearing problem
   (wrong words recognised) from a doing problem (right words, wrong
   action).
3. **What actually happened** on screen, including nothing happening.
4. **A screenshot of the Diagnostics card**, if the build shows one.

## Classify the failure before reporting

| Symptom | Likely layer | Also note |
| --- | --- | --- |
| Wake word ignored | Listening / microphone | Quiet room or noisy? Battery saver on? |
| Caption shows wrong words | Speech recognition | Language spoken (English, Hindi, Hinglish) |
| Caption right, nothing happens | Command handling | App name exactly as spoken |
| Wrong thing tapped | Screen reading | Which app and screen were open |
| Works once, then stops | Service / battery | Phone brand and Android version |

## Always include

- Phone model and Android version (for example, iQOO/vivo builds
  restrict Accessibility and background services differently).
- App version from the About or Diagnostics screen.
- Whether it worked before, and what changed (update, new phone,
  permission reset).

## Never include

- Passwords, OTPs, UPI PINs, or screenshots showing them.
- Private messages or personal data unrelated to the bug.
- Recordings of other people without their permission.

## A model report

> Command: "Arjuna, YouTube kholo". Caption: "YouTube kholo".
> Happened: orb spun, YouTube did not open. Phone: iQOO, Android 14.
> App version: see Diagnostics screenshot attached. Worked yesterday;
> stopped after the update.

That report can be acted on the same day. Compare it with "voice not
working pls fix" — same bug, no way in.
