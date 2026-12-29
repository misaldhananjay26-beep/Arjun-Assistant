# Error recovery

A voice agent fails in public: the room is watching and the phone is in
someone else's hand. Recovery behaviour matters as much as the happy path.

## Principles

1. **Never claim success without evidence.** "Done" is spoken only after the
   screen actually changed or the target app is in the foreground.
2. **Retry once, differently.** If a real-button click does nothing, retry
   with a gesture at the same coordinates. A second identical attempt is
   wasted time.
3. **Fail in the user's language, in one sentence.** Say what could not be
   done and the one thing the user can try, e.g. "WhatsApp nahi khula —
   ek baar khud khol ke dekho, phir mujhe bolo."
4. **Leave the phone usable.** A failed command must never leave a
   half-typed message, a stuck overlay, or a listening loop running.
5. **Log the failure shape, not the content.** Record command type, target
   app, and failure step for diagnostics; never record message text.

## Failure ladder

| Step | Action |
| --- | --- |
| Click produced no screen change | Retry as gesture, then report |
| Target app not installed | Name the app, stop, do not open a store unasked |
| Speech not understood twice | Ask the user to type or tap instead |
| Network unavailable | Fall back to on-device commands, say so plainly |
| Accessibility service off | Guide the user to the exact settings toggle |

## What not to do

- Do not loop retries silently while the user waits.
- Do not apologise repeatedly; one clear sentence, then stop.
- Do not open unrelated screens "to check" during recovery.
