# Hinglish Command Guide

Many users naturally mix Hindi and English in one sentence. Arjun Assistant
should understand that mix instead of forcing pure English. Captions use the
en-IN locale, and command matching should accept common Hinglish phrasings
for the same local actions.

## Example phrasings to support

| Intent | English | Hinglish variants |
| --- | --- | --- |
| Open app | "Open YouTube" | "YouTube kholo", "YouTube open karo" |
| Scroll down | "Scroll down" | "Neeche scroll karo", "Thoda neeche" |
| Scroll up | "Scroll up" | "Upar scroll karo", "Thoda upar" |
| Go back | "Go back" | "Wapas jao", "Back karo" |
| Tap item | "Tap search" | "Search pe tap karo", "Search dabao" |
| Stop | "Stop" | "Ruko", "Bas, stop" |
| Type text | "Type hello" | "Hello likho", "Hello type karo" |

## Matching rules

- Normalise common spelling variants from speech recognition
  (`karo` / `karro`, `kholo` / `kholo`, `neeche` / `niche`) before matching.
- Prefer the action verb plus the target noun; ignore filler words such as
  "please", "zara", "thoda" unless they change the amount (for example,
  "thoda neeche" means a short scroll).
- If two intents match equally well, ask one short clarification question
  instead of guessing — especially before typing or sending anything.
- Never treat a Hinglish phrase as a password, OTP or payment instruction.
  Those are never spoken to the assistant (see SAFE-ACTIONS-POLICY.md).

## Testing

Add every new phrasing to the command-routing test set with at least one
noisy variant, and test on a real device in a room with background noise.
A phrasing is only "supported" after it works on device, not only in unit
tests.
