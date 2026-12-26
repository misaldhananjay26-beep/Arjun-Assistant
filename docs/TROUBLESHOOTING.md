# Troubleshooting

Work through the symptom that matches what you see. Most failures on
Android are a permission that an OEM battery saver switched off, not a
broken install, so check permissions before reinstalling.

## Arjun does not hear me

1. Open the in-app Diagnostics screen and confirm microphone status.
2. Check Android Settings > Apps > Arjun Assistant > Permissions >
   Microphone is allowed.
3. Speak in a quiet room first and watch the live captions. If captions
   appear, recognition works and the problem is command matching, not
   the microphone.
4. Captions default to Indian English (en-IN). English, Hinglish and
   Hindi commands are supported; very fast or whispered speech is the
   most common cause of a misheard command.

## It heard me, but nothing happened

1. Confirm **Arjun Controls** (Accessibility) is still enabled. Without
   it, app-opening and local commands work, but tapping, scrolling and
   typing inside other apps cannot.
2. On iQOO/vivo and some other OEMs the Accessibility toggle can be
   greyed out: open App info, open the menu, choose **Allow restricted
   settings**, then enable Arjun Controls again.
3. Try a simple command such as "Scroll down" or "Click first" in an
   app with clearly labelled buttons. Arjun reads the accessibility
   tree (real buttons and labels) before considering a screenshot, so
   apps that draw everything as a canvas give it less to work with.

## Listening stops in the background

1. Set Battery to **Unrestricted** for the app.
2. Allow **Autostart** if your phone offers it.
3. Reopen the app and tap the mic once to restart the voice session.

## The floating orb is missing

The orb needs the Overlay (draw over other apps) permission from the
SETUP card. If it disappeared after an update, re-check that permission
first; some OEMs reset it.

## "App not installed" when updating

Builds from V29 onward use a new signing key, so Android cannot install
them over an older build. Uninstall the old app once, install the new
APK, and later updates install over the top again. Uninstalling removes
app data, so redo the SETUP card permissions and re-enter your optional
cloud API key afterwards.

## Still stuck?

Send a report using the checklist in [SUPPORT.md](../SUPPORT.md).
Never include passwords, OTPs, UPI PINs or API keys in a report.
