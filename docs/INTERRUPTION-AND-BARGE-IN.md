# Interruption and barge-in

Arjun should always be interruptible. If the user starts speaking while
Arjun is speaking or acting, the user wins — a voice assistant that
cannot be stopped feels broken and, for accessibility users, can be
genuinely unsafe.

## Rules

1. **Wake word interrupts everything.** Hearing the wake word stops any
   spoken reply immediately and starts a fresh listening turn.
2. **Stop means stop.** "Stop", "cancel" and "ruk jao" halt the current
   action where it is safe to do so, and Arjun confirms briefly on
   screen. Spoken confirmation stays off unless the user enabled it.
3. **No finishing the sentence.** When interrupted, Arjun does not
   complete the old reply after the new command. The old turn is
   discarded.
4. **Partial actions are reported honestly.** If a tap or scroll already
   happened before the interruption, Arjun says what already changed
   instead of pretending nothing happened.

## What to test on a real phone

- Interrupt a long spoken reply with the wake word; audio must cut
  within a fraction of a second, not after the sentence.
- Say "stop" mid-scroll and check the screen settles where it is.
- Interrupt twice in a row and confirm the third command still routes
  normally (see `COMMAND-ROUTING.md`).
- Check that an interrupted turn never replays its reply later.
