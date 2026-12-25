# Frequently asked questions

## Is Arjun Assistant free?
Yes. It is open source under the MIT licence. There is no subscription
and no Arjun server. Optional cloud features use your own free API key
(Gemini, Groq or OpenRouter), stored encrypted on your device.

## Which languages can I speak?
English, Hinglish and Hindi. Captions default to Indian English
(en-IN), and Hindi commands are understood and bridged to the same
command grammar.

## How do I wake it?
Say **"Arjuna"**, or tap the mic / floating orb. Long-press the orb
to stop a session, tap it to interrupt while it is working.

## Why does it need Accessibility (Arjun Controls)?
So it can tap, scroll and type in other apps for you — for example
"Click first" or "Scroll down". It reads the accessibility tree
(real buttons and labels) before ever considering a screenshot.
Without this permission, app-opening and local commands still work,
but in-app control does not.

## Will it enter my passwords, OTPs or UPI PIN?
Never. Arjun refuses password, OTP and UPI PIN entry. It can open a
payment app by name, but the PIN is always typed by you. Sensitive
actions such as payment, send or delete ask for confirmation first.

## Why did listening stop after some time?
Usually the phone's battery manager killed the background service.
Set battery to unrestricted and allow autostart for Arjun Assistant
(iQOO/vivo and similar OEMs are strict about this). See the
Troubleshooting section in the README.

## The update will not install over the old version. Why?
V29 onward uses a new signing key. Uninstall the old app once, then
install the new version; after that, updates install over again.

## Something is not working. What should I send?
Open the Diagnostics card in the app and share a screenshot with
your issue, plus the exact command you spoke and what happened.
That makes bugs fixable instead of guessable.
