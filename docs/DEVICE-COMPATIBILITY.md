# Device compatibility matrix

Voice control behaviour varies a lot between Android brands because each
maker changes background limits, accessibility behaviour and gesture handling.
This matrix keeps that reality visible instead of assuming one phone speaks
for all of them.

## How to fill a row

Test on the real device, then record: wake word, steady listening, opening
apps, tapping real buttons, scrolling, typing into a field, interrupting a
command, and silence after a command finishes. Mark each cell Pass, Fail or
Not tested, with the app version and Android version.

| Device | Android | App version | Wake | Listen | Open | Tap | Scroll | Type | Interrupt |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| (add device) |  |  | Not tested | Not tested | Not tested | Not tested | Not tested | Not tested | Not tested |

## Rules

- Never copy a Pass from one brand to another; background and accessibility
  rules are exactly where brands differ.
- A Fail stays in the table until a newer app version passes on that same
  device. Deleting failures hides the work that matters most.
- Note the exact symptom (listens but does not tap, opens the wrong app,
  loops) so fixes can be verified against the original failure.
- Emulator results may be recorded, but they never replace a real-phone row.
