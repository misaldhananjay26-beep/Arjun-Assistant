# Offline behaviour

Arjun is local-first: no subscription and no server of its own. This
page sets expectations for what keeps working without a network
connection, so users are never surprised mid-task.

## Should work fully offline

- Wake-word listening and local command matching.
- Opening installed apps by name.
- Accessibility actions: tap, scroll, type into the focused field, back,
  home and recents.
- On-device speech recognition where the phone provides it, with
  captions shown in the user's language.

## May need a connection

- Commands that hand off to another app's online service (for example,
  playing a video or sending a message) depend on that app, not Arjun.
- Some phones only offer cloud speech recognition for certain
  languages; on those devices voice input can degrade offline while
  touch control keeps working.

## Failure behaviour

- If a step needs the network and there is none, Arjun says so plainly
  and stops — it never claims an app opened or a message sent when it
  did not.
- Offline failures must not retry in a loop and drain battery; see
  `BATTERY-AND-BACKGROUND.md`.
- When connectivity returns, Arjun does not replay stale commands from
  the offline period.
