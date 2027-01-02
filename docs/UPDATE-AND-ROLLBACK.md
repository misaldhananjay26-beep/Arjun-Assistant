# Update and Rollback Guide

This guide helps testers install a new Arjun Assistant build safely and go
back if something breaks. It contains no credentials — signing material is
never stored in this repository.

## Before updating

1. Note your current version from the app's About screen.
2. Export or screenshot any custom settings you care about.
3. Charge the phone above 30% and stay on a stable connection.
4. Download the new build only from the link shared by the maintainer.

## Installing

- Installing over the previous version normally keeps your settings.
- If Android refuses with a signature mismatch, that means the signing key
  changed between builds. Uninstall the old version once, then install the
  new build fresh. This is expected after a key rotation and is not a
  corrupted download.
- After installing, re-check the accessibility service and microphone
  permission — Android may reset them after an uninstall.

## Smoke test after every update

1. Wake the assistant with "Arjuna" and confirm it listens.
2. Open one app by voice and confirm it actually opens.
3. Scroll and tap by voice in that app.
4. Interrupt a spoken reply by speaking over it (barge-in).
5. Confirm captions appear and the assistant goes quiet after finishing.

## Rolling back

If the smoke test fails, reinstall the previous known-good build the same
way, note the failing version and the exact step that failed, and report it
with device model and Android version. Do not keep retrying a broken build
on a phone you depend on daily.
