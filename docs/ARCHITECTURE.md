# Architecture

Arjun Assistant is a layered voice agent. Each layer exists so the
common case is instant and the hard case is still possible.

```
voice
  -> Perception    accessibility tree first, screenshot last
  -> Routing       FastPath local grammar, cloud only if open-ended
  -> Execution     tap / scroll / type / deep links
  -> Verification  re-read the screen, confirm before saying done
  -> Memory        taught commands and routines, on-device
```

## Perception
The accessibility tree gives real buttons, labels and text fields,
so clicks land on actual UI elements instead of guessed pixels.
Screenshots are a fallback, not the default.

## Routing
Direct commands ("Open YouTube", "Torch on karo", "Kharcha 200
chai") match a local grammar in English, Hinglish and Hindi and run
immediately — no model, no network, no waiting. Only open-ended
requests go to the optional cloud brain with the user's own key.

## Execution
Actions run through Arjun Controls (Accessibility): tap by label or
by position ("Click first"), scroll, type, go back, screenshot.
Known apps open by package/deep link instead of screen hunting.

## Verification
After acting, the screen is read again to confirm the result before
reporting success. "Done" must mean it visibly happened.

## Memory
Custom taught commands ("Yaad rakho jab main bolu X to Y karo"),
tasks, expenses and habits live on-device. No account, no server.

## Key files
| File | Role |
|---|---|
| `FastPath.kt` | Instant local grammar (EN/Hinglish/Hindi) |
| `OfflineBrain.kt` | Local action planner |
| `CloudBrain.kt` | Optional BYO-key cloud, batched actions |
| `SessionService.kt` | Voice session, recognizer, overlay orb |
| `ArjunaControlsService.kt` | Accessibility tap/scroll/type |
| `Normalize.kt` | Devanagari to Roman command bridge |
| `Diag.kt` | On-device diagnostics |

See [ADVANCED-ROADMAP.md](ADVANCED-ROADMAP.md) for where this goes next.
