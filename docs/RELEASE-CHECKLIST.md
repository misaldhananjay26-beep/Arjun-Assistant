# Release checklist

Use this before publishing any Arjun Assistant build. A release is
not ready because it compiled; it is ready when it installs, listens,
obeys, and contains nothing private.

## Before building

- [ ] Version name and version code are bumped together.
- [ ] `CHANGELOG.md` says what changed in plain language.
- [ ] No debug flags, test accounts, or sample data ship in the build.
- [ ] Known limits are written down honestly (for example, a feature
      that still needs a real-device check is not called finished).

## Signing and secrets — check the exact file list

- [ ] List every file that will be committed or uploaded and read it.
- [ ] No keystore, signing properties, `.env`, token, password, or
      private-key file is in that list.
- [ ] `.gitignore` covers signing material and local config, and the
      ignore rules are verified on the remote after pushing.
- [ ] If a credential was ever pushed, treat it as exposed: rotate it
      first, then remove the file. Deleting a file does not undo the
      exposure, because it remains in history.

Note for upgraders: builds signed with a new key cannot install over
an old-key build. When the signing key changes, say so in the release
notes and tell users to uninstall the old app once, then install the
new build; later updates install over it normally.

## Real-device check

- [ ] Fresh install opens without a crash and setup completes.
- [ ] Saying "Arjuna" wakes it; listening does not loop on and off.
- [ ] Captions stay in en-IN for English/Hinglish speech.
- [ ] Open, click, scroll, and type commands visibly happen, fast.
- [ ] Barge-in interrupts a running task.
- [ ] Spoken reply after a command is off by default.
- [ ] Password, OTP, and UPI PIN entry is refused, never typed.

## After publishing

- [ ] Download the published build once and install that exact file.
- [ ] Confirm the release page, version, and notes match the build.
- [ ] Watch the first bug reports against `docs/TROUBLESHOOTING.md`
      and update it when a new failure pattern appears.
