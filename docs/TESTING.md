# Manual testing checklist

Arjun Assistant is voice-first, so the real test is on a real phone.
Run this list before calling a build good.

## Install and setup
- [ ] Fresh install opens without a crash
- [ ] Setup card walks through Microphone, Overlay, Arjun Controls,
      Autostart and Battery in order
- [ ] On iQOO/vivo, restricted-settings step is shown for Accessibility
- [ ] Update installs over the previous build (same signing key)

## Listening
- [ ] Saying "Arjuna" wakes it reliably in a quiet room
- [ ] Captions stay in en-IN for English/Hinglish speech
- [ ] Hindi command is understood, not translated into nonsense
- [ ] Listening does not loop on/off when idle
- [ ] Tapping the orb interrupts a running task (barge-in)
- [ ] Spoken reply after a command is OFF by default

## Commands (each must visibly happen, fast)
- [ ] "Open YouTube" opens YouTube
- [ ] "YouTube kholo" opens YouTube
- [ ] "Scroll down" scrolls the current app
- [ ] "Click first" taps the first button
- [ ] "Torch on karo" turns the torch on
- [ ] "10 minute ka timer lagao" sets a timer
- [ ] "Kharcha 200 chai" then "Aaj ka total kharcha" matches
- [ ] Teach a custom command, then use it

## Safety
- [ ] Asking it to type a password / OTP / UPI PIN is refused
- [ ] Payment app opens by name, PIN entry is left to the user
- [ ] Send/delete actions ask for confirmation first

## Reporting a failure
Note the exact command, what the caption showed, what actually
happened, and attach a Diagnostics card screenshot. "Not working"
without these four things cannot be fixed.
