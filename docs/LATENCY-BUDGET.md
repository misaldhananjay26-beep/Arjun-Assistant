# Latency Budget

Arjun Assistant should feel instant. The target for a simple local command
(open an app, scroll, tap a visible control) is 1–5 seconds from the end of
speech to the visible result. This page splits that budget so a slow build
can be diagnosed stage by stage instead of by guesswork.

## Stage budget (simple local command)

| Stage | Budget | Notes |
| --- | --- | --- |
| Wake-word confirmation | < 300 ms | Local only; no network wait |
| Speech end detection | < 500 ms | Short silence window, tunable per user |
| Speech-to-text (on device) | < 1 s | en-IN model; partial results shown as captions |
| Command routing | < 100 ms | Deterministic local matching first |
| Accessibility action | < 500 ms | One action, then verify the screen changed |
| Spoken / visual confirmation | < 300 ms | Captions first; voice reply is opt-in |

Network-backed answers are allowed to take longer, but the UI must show
progress within 300 ms so the user never wonders whether they were heard.

## How to measure

1. Use a stopwatch on a second phone, or screen-record with the clock visible.
2. Run each command five times: cold start, warm start, low battery saver on,
   on mobile data, and with another app in the foreground.
3. Record median and worst case, not just the best run.
4. Note the exact device, Android version and app version with every result.

## Regression rule

If a change pushes the median simple-command time above 5 seconds on the
reference device, treat it as a bug, not a trade-off, until the slow stage
is identified. Speed claims in release notes must come from these
measurements, never from emulator timings.
