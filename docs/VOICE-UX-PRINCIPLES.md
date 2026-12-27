# Voice UX principles

Arjun Assistant is used by speaking, often while the user's hands or
eyes are busy. These principles decide how a command should behave
before any code is written.

## 1. The user must see that it heard

Live captions show what was recognised, in the language the user
spoke. If recognition is unsure, showing the caption and asking is
better than silently doing the wrong thing.

## 2. Fast local actions first

Common commands (open an app, torch, timer, scroll, tap) should run
on the device in a few seconds. A voice assistant that thinks for
half a minute about "open YouTube" has already failed, however smart
the answer would have been.

## 3. Interruptible, always

The user can stop a running task by speaking again or tapping the
orb (barge-in). No task should hold the microphone hostage, and
listening must never loop on and off by itself.

## 4. Quiet by default

After a command succeeds, the result on screen is the confirmation.
Spoken replies after commands are off by default and only on when
the user turns them on. Success should be visible, not announced.

## 5. Confirm before anything hard to undo

Sending a message, deleting something, or changing a setting asks
first and shows exactly what will happen. Read-only actions (opening,
scrolling, searching) do not need confirmation.

## 6. Some things are never typed

Passwords, OTPs, and UPI PINs are never entered by the assistant,
even if asked. It may open the right app or screen; the secret is
typed by the user alone. This rule has no settings toggle.

## 7. Fail honestly

If a command cannot be done, say what was tried and what blocked it
(missing permission, app not found, screen not readable). Never claim
an action happened when it did not — a false "done" destroys trust
faster than a slow one.

## 8. One wake word

The wake word is just "Arjuna". Short, distinct, and the same in
every language the assistant supports, so users never guess which
name to say.
