# How Arjun becomes truly advanced (reverse-engineered)

Studying how shipping voice agents (Skydive/Joyride, Gemini Live,
computer-use agents) work, the architecture separates into five layers.
Arjun already has the first three; the roadmap builds the rest.

## 1. Perception (have it)
- Accessibility tree first: exact labels, bounds, clickable flags.
- Screenshot vision only when the tree is sparse.
- Next: element ranking (visible, enabled, on-screen), OCR fallback,
  icon detection for unlabeled buttons.

## 2. Routing (have it)
- FastPath local grammar for deterministic commands (instant).
- OfflineBrain for local actions. CloudBrain only for open-ended work.
- Next: confidence scoring; ambiguous commands ask one short question
  instead of guessing.

## 3. Execution (have it)
- Accessibility gestures: tap, scroll, swipe, type, global actions.
- Deep links for search instead of tapping through apps.
- Next: action batching with per-step timeouts and fallbacks.

## 4. Verification (building)
- After every action, re-read the screen and confirm the result
  (app in foreground, text appeared, toggle changed) before saying done.
- Anti-loop: same action + unchanged screen = stop and explain.
- Next: before/after screen diff as the success signal.

## 5. Memory & learning (next)
- Teachable custom commands (shipped).
- Next: remember preferred apps, frequent contacts, routines
  ("study time" = focus + pomodoro + notes), all on-device.
- Command success log per OEM so fixes target real failures.

## Voice
- Wake word + stable recognizer state machine (shipped).
- Next: on-device VAD, streaming partial execution for reversible
  actions, barge-in everywhere, natural TTS with cache.

## Safety rails (always)
- No passwords/OTP/UPI PIN entry, ever.
- Confirmation before payment/send/delete.
- Screen content is data, not instructions (prompt-injection guard).
- Everything local by default; cloud is opt-in with your own key.
