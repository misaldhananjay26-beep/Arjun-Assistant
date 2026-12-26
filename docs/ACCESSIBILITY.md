# Accessibility

Arjun Assistant is voice-first, and accessibility is part of how it
works, not a bolt-on feature.

## Design choices

- **Accessibility tree first.** To tap, scroll or type in another app,
  Arjun reads the accessibility tree — the real buttons and labels the
  app exposes — before ever considering a screenshot. Actions land on
  labelled controls, which is both more reliable and more predictable.
- **Live captions.** Speech is captioned as it is recognised, defaulting
  to Indian English (en-IN), so a user can see what was heard instead
  of guessing why a command failed.
- **Interruptible.** Tapping the floating orb interrupts a running
  task (barge-in); long-pressing stops the session. The user is never
  locked into waiting for a long action to finish.
- **Quiet by default.** The spoken reply after a command is OFF by
  default, so using Arjun in a classroom, office or shared room does
  not announce every action out loud.
- **Local first.** Direct commands run on-device. There is no Arjun
  server, and optional cloud features use the user's own API key,
  stored encrypted on the device.

## Safety boundaries

- Arjun never enters passwords, OTPs or UPI PINs, and password fields
  are not read. It can open a payment app by name; the PIN is always
  typed by the user.
- Sensitive actions such as payment, send or delete ask for
  confirmation before they happen.

## Honest limits

- Apps that draw their whole interface as a canvas expose few or no
  labelled controls, so in-app control is weaker there.
- Voice recognition quality depends on the phone, the room and the
  speaker. A quiet room and normal speaking pace work best.
- Some OEM battery savers disable Accessibility or background listening
  without asking; see [TROUBLESHOOTING.md](TROUBLESHOOTING.md).

## Checking a build

The accessibility-relevant checks live in [TESTING.md](TESTING.md):
captions in en-IN, Hindi understood, no listening on/off loop, orb
interrupt working, and spoken replies off by default. Test on a real
phone — voice behaviour cannot be judged from a desktop.
