# Wake Word Tuning

Arjun wakes on the phrase "Arjuna". Tuning that trigger is a balance:
too sensitive and the phone wakes during normal conversation, too strict
and the user has to repeat themselves, which breaks trust fast.

## What to measure

- **False accepts:** wakes when nobody said the phrase. Track the setting
  (TV playing, classroom noise, another person talking) with each report.
- **False rejects:** the phrase was said clearly and nothing happened.
  Note distance from the phone and whether the screen was off.
- **Latency:** time from the end of the phrase to the listening indicator.
  Target under one second on a mid-range phone.

## Tuning rules

1. Change one variable at a time (threshold, phrase model, audio gain)
   and re-run the same spoken test set before and after.
2. Keep a fixed test set: ten recordings of "Arjuna" from different
   speakers, ten similar-sounding words, and one minute of background
   speech. A change that helps one speaker but hurts the set is rejected.
3. Prefer a slightly strict trigger plus a clear retry cue over a loose
   trigger that interrupts people. An unwanted wake feels like spying;
   a missed wake only feels slow.
4. Screen-off wake depends on hardware support and varies by device, so
   document it per device instead of promising it everywhere.

## Reporting a problem

Include the phone model, Android version, distance, background noise,
and whether the wake was missed or unwanted. Never attach recordings
that contain other people's private conversations.
