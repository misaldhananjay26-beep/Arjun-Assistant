# Gesture verification

A tap or swipe is not done because it was dispatched. It is done when the
screen changes the way the command expected.

## Verify before retrying

1. Capture the visible state before the gesture: foreground app, focused
   element, and any text that identifies the screen.
2. Dispatch one gesture.
3. Wait briefly, then compare the new state with the expected result.
4. If the expected change happened, stop — do not tap again.
5. If nothing changed, retry once with a slightly adjusted target.
6. If the screen changed unexpectedly, stop and report what is now visible
   instead of guessing the next step.

## Why this matters

- Double taps can submit forms twice or open the wrong item.
- A slow app can look unresponsive for a second; retrying too fast makes
  the final state unpredictable.
- Reporting the actual screen keeps the user in control when automation
  cannot be sure.
