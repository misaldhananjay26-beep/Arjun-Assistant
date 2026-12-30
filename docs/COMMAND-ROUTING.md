# Command routing

Arjun Assistant should answer the fastest safe route first, then fall back
only when that route cannot complete the request.

## Routing order

1. **Local device actions** — open an app, toggle a setting, or run a known
   shortcut. These need no network and should finish first.
2. **On-screen actions** — if the target is visible, tap, scroll, or type
   only after checking the current screen matches the request.
3. **Known web destinations** — open the exact site the user named instead
   of searching for it.
4. **General questions** — answer directly when the reply is short and
   does not need live information.
5. **Clarification** — ask one short question when two routes are equally
   likely and choosing wrong would change something on the device.

## Rules

- Never claim an action finished before the screen or device state proves it.
- If a route fails twice, stop repeating it and explain the blocker in one line.
- Passwords, OTPs, and payment PINs are never typed or spoken by the assistant.
- After a command completes, stay silent unless the user asked for a spoken reply.
