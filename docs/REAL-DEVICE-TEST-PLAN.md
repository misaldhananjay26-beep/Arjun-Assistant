# Real-device test plan

Emulator passes are not evidence for a voice agent. Every release is
checked on physical phones before it is called working.

## Minimum device set

- One low-RAM phone (2–3 GB) — the performance floor.
- One mid-range phone from a different brand than the developer's.
- One phone with a heavily customised OEM skin, where accessibility
  behaviour differs most from stock Android.

## Five-minute smoke script

1. Wake the assistant by voice with the screen on; time the response.
2. "YouTube kholo" — app in foreground, spoken confirmation matches.
3. Search inside the app by voice; verify text landed in the search box.
4. Scroll twice by voice; verify the feed actually moved.
5. Interrupt mid-sentence with the stop word; listening ends at once.
6. Repeat steps 2–4 with Wi-Fi and mobile data off.
7. Lock and unlock the phone; wake word still works afterwards.
8. Reboot; confirm wake behaviour matches the documented limits.

## Recording results

For each device note: model, Android version, RAM, pass/fail per step,
and the exact words that failed. A step that only works after a second
try is recorded as a fail with a note, not a pass.

## Release gate

No release is announced while step 2, 3 or 5 fails on any device in the
set. Known limits are written in the release notes, not discovered by
users.
