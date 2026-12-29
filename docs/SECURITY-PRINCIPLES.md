# Security principles

Arjun acts on the user's phone with powerful permissions. These rules are
not features to add later; they bound every command the assistant accepts.

## Hard boundaries

- **Never handle secrets.** Passwords, OTPs, UPI PINs and recovery codes
  are typed by the user, always. The assistant stops and hands over.
- **Payments need the user's hand.** The assistant may open a payment app
  and prepare a screen, but the final PIN entry and confirmation are the
  user's alone.
- **No silent sending.** Messages are shown or read back before sending
  unless the user has explicitly turned that confirmation off.

## Data rules

- Voice processing stays on-device where the platform allows it; when a
  cloud service is used, the user is told which one and why.
- Command history stores intent and outcome, not message bodies or
  contact details.
- Diagnostics shared for bug reports are reviewed by the user first and
  contain no personal content.

## Permission honesty

- Every permission request explains, in plain language, what breaks
  without it.
- Accessibility access is used only to perform actions the user asked
  for, never to observe other apps in the background.
- If a permission is revoked, the assistant degrades gracefully and says
  which commands stopped working.

## Signing and releases

- Release signing keys never enter the repository, in any file, ever.
- A key change is announced in release notes with its reinstall
  consequence before users meet it as a surprise.
