# Arjun Assistant — 30-hour improvement run (started 2026-12-23 20:50 IST)

Misal: "update our assistant app more and more, more useful, more faster,
more commands. Work for next 30 hours, keep updating."
Note: work happens in iterations; each APK same signing, installs over
previous. Headless build/verify only — Misal's iQOO test decides.

## V18 (2.7.0) — reliability + speed
- BUG FIX: listen watchdog existed but was never armed — if the speech
  engine went silent with no callback, listening died forever. Now armed
  on every listen start.
- Restart beep throttled (max once/8s): the beep on every restart was
  the on/off loop Misal heard.
- Recognizer alternatives: picks first alternative the grammar
  understands instead of blindly the engine's first guess.
- Faster restarts: silence/no-match 500→250ms, wake 800→400ms,
  resume 220→120ms, interrupt 180→120ms. Busy engine cancelled before
  restart so it cannot eat the next command.
- Listening starts directly on main thread (no extra post delay).
- Done feedback shows measured time, e.g. "✓ Gmail khol diya. (0.8s)".
- App-search: polls for Search button (220ms) instead of fixed
  900+450+250ms sleeps. Tap gesture 90→60ms, swipe 350→260ms,
  scroll-search wait 650→450ms.

## V19 (2.8.0) — more commands
- Scroll left/right, swipe up/down/left/right.
- Long press by name ("long press Settings") and "yahan long press".
- Double tap by name.
- Edit: select all / copy / paste / cut / delete last word /
  sab delete / enter dabao (focused field only, never password fields).
- Date/day answer ("aaj ki date", "kaunsa din hai").
- Help command ("commands batao", "kya kya kar sakte ho").
- Notifications padho: opens shade and reads it.
- Torch/flashlight in fast path; volume/brightness by percent
  ("volume 50 percent karo"); reminder ("10 minute baad yaad dilao");
  percent calculator ("200 ka 15 percent").
- Hindi dictionary: neeche/upar/dabao/likho/date/madad + number words
  ek–das (timer/alarm in Hindi words).

## V20 (2.9.0) — fixes + more
- ORDER BUG FIX: "volume 50 percent" was swallowed by generic volume.
  Percent now checked first.
- Share text ("share karo ..."), SMS compose ("sms bhejo <number>
  <text>", user presses send), music band karo.
- Repeat last command ("phir se karo", "dobara karo", "again").
- More app aliases: gallery, files, clock, notes/keep, calculator,
  spotify, twitter/x, linkedin, facebook, snapchat, zoom, meet,
  mail, browser.

## V21 (3.0.0)
- Repeat-command fix: resolved before busy flag (V20 version would
  have dead-ended). Current latest — install this one.

## Phone test (iQOO), in order
1. Install V21 over V17 (do not uninstall). Open app, SETUP card:
   mic ✓, overlay ✓, Arjun Controls ✓ (App info → Allow restricted
   settings if greyed), autostart + battery unrestricted if offered.
2. Mic → "Open Gmail" (orb should stay over Gmail, done time shown)
3. "Scroll down" → "Scroll left" → "Click on that"
4. "YouTube kholo" → "phir se karo" (repeat) → "Home jao"
5. "Torch on karo" → "Torch band karo"
6. "Volume 50 percent karo" → "Brightness 80 percent karo"
7. "200 ka 15 percent" → "Aaj ki date batao" → "Commands batao"
8. Any text field: "type hello dost" → "select all" → "copy karo"
   → "sab delete karo" → "paste karo"
9. "Long press Settings" (on home screen icon) / "Notifications padho"
10. Wake word mode: "Hey Arjun" → "battery kitni hai"
11. Leave it listening 2 minutes silently: no beep loop, then speak
    a command — it should still obey (watchdog).
Screenshot exact step + status line wherever it sticks.

## Known limits / next steps (continuation)
- No device here: all verification is build + signature + manifest.
- Call-by-contact-name needs READ_CONTACTS permission + confirm flow;
  not added yet (privacy decision for Misal).
- Currency conversion needs live rates; not faked.
- Partial-result early execution deliberately NOT used (broke next
  command in V16/V17 history).
- Next: on-device recognizer option test, command history replay UI,
  per-app search improvements, Hindi TTS voice check, battery use of
  wake mode measurement on device.

## V22 (3.1.0) — "Arjuna" wake word, ON by default
Misal (2026-12-23 21:04 IST): "It's should be on whenever I will
say Arjuna."
- Wake phrase is now just **"Arjuna"** (primary). Also accepted:
  "Arjun", "Hey Arjun(a)", "Ok Arjuna", recognizer variants
  (arjun a, arjoona, arjoon, arjune) and Devanagari अर्जुना/अर्जुन
  via Normalize.
- **ON by default**: opening the app with mic permission granted
  arms wake listening automatically (foreground service +
  persistent notification "👂 Arjuna — bolo Arjuna" with Stop).
  Clear toggle in Language + Shortcuts: `Bolo: "Arjuna" wake
  word: ON/OFF`; battery cost stated in UI. Toggle OFF stops
  wake listening and stays off.
- Exact "Arjuna" wakes instantly from partial results, vibrates,
  orb shows "🎙️ Haan, bolo…" and listens for the command — no tap.
- One breath works: "Arjuna, YouTube kholo" waits for the final
  result (command not cut in half), strips the wake word and runs.
- False-trigger guards: wake word must be at the START of what was
  heard (mid-conversation mention does not trigger), low-confidence
  alternatives (≤0.25 when scores reported) skipped, 2.5s cooldown,
  wake ignored while busy/barge-listening. Just "Arjuna" during an
  active session = attention ("Haan, bolo…"), not a command.
- Wake-started session: follow-up commands keep working for a
  45-second window (extended by each command), then it falls back
  to wake listening ("👂 Bolo: Arjuna"). Manual mic sessions never
  fall back. Mic button tap while wake-armed = talk now (was: stop).
- Spoken reply after commands still OFF by default. No new
  permissions. Same signing (SHA-256 1f08a792…), installs over V21.
- Honest limits: free recognizer, so occasional false wake in
  noisy rooms / TV mentioning similar words is possible; always-on
  mic uses more battery; after phone restart, open the app once to
  re-arm (Android blocks mic foreground service from boot);
  iQOO autostart + battery-unrestricted still needed or the phone
  may kill wake listening in background.

### V22 phone test (iQOO), in order
1. Install V22 over V21 (do not uninstall). Open app once —
   notification "👂 Arjuna — bolo Arjuna" + orb "👂 Bolo: Arjuna"
   should appear by itself (mic permission already granted).
2. Home screen par jao, bolo: **"Arjuna"** → vibrate + "Haan,
   bolo…" → bolo **"YouTube kholo"** → YouTube khulna chahiye.
3. Ek saans mein: **"Arjuna, Gmail kholo"** → seedha Gmail.
4. "Arjuna" → "scroll down" → phir bina Arjuna bole "scroll down"
   (45s window mein follow-up chalega). 1 minute chup raho →
   orb wapas "👂 Bolo: Arjuna" → phir "Arjuna, battery kitni hai".
5. Toggle test: app → Language + Shortcuts → wake word OFF →
   "Arjuna" bolne par kuch nahi hona chahiye → wapas ON → phir
   "Arjuna" chalega.
6. Notification mein Stop dabao → wake band. App dobara kholo →
   wake khud ON ho jayega (default ON hai).
Jahan atke, exact step + status line screenshot.

## V23 (3.2.0) — URGENT listening fix + Diagnostics
Misal (2026-12-23 21:17 IST, iQOO): "it is not working not listening
to me not following my commands solve these errors".

### Root causes found (deep audit)
1. **Stale recognizer callbacks killed fresh sessions.** Cancel/destroy
   (wake trigger, interrupt, watchdog) left the old engine's late
   onError/onResults alive; they set listening=false and cancelled the
   NEW session -> on/off death loop, commands eaten. FIX: every
   recognizer gets a generation; stale callbacks ignored; cancel always
   recreates the engine; single serialized pending-start.
2. **Wake mode error loop never recovered.** onError in wake mode just
   restarted every 400ms forever, never recreating a stuck engine
   (BUSY/CLIENT/AUDIO). FIX: same recovery as session — recreate +
   backoff to 5s cap, never gives up, error shown in Diagnostics.
3. **Busy flag dropped commands silently + could hang forever.**
   runCommand returned silently while busy; a hung cloud/accessibility
   task blocked listening forever. FIX: one-deep command queue +
   30s busy watchdog that frees listening.
4. **Mic start blocked by missing cloud key.** startSession returned
   without starting if a cloud brain was selected without a key —
   mic appeared dead. FIX: listening always starts; direct commands
   work offline; only open-ended tasks explain the key.
5. **Wake cooldown swallowed commands** (2.5s return). FIX: cooldown
   never eats a command; clear commands in wake mode are obeyed even
   without the wake word.
6. **Silence cuts too aggressive** (450/300ms) chopped Hinglish ->
   NO_MATCH. FIX: 1100/800ms, min 500ms.
7. **Language fallback ping-ponged the saved pref** en<->hi forever.
   FIX: session-only language cycle en-IN -> hi-IN -> en-US.
8. **Foreground-service crash silent** (Android 14 mic FGS without
   permission throws). FIX: caught, exact reason in Diagnostics.
9. **Fake "done"**: YouTube/Google/Instagram search and timer/alarm/
   dial/camera/settings/share/SMS used plain service startActivity
   (background-launch blocked on iQOO) and reported success anyway.
   FIX: all routed through launch() (accessibility context first);
   search results checked, plain reason if blocked.
10. **Voice screen trapped the user**: wake-armed counted as running,
    full-screen session covered SETUP; back button left the app.
    FIX: wake mode never covers home; back/pause minimises to home UI.
11. Watchdog killed long speech at 12s (not re-armed on partials).
    FIX: 15s, re-armed on ready/beginning/partial.

### Diagnostics (new card, right under SETUP)
Version, phone/Android, mic/notifications/overlay/Controls (enabled +
live), battery-unrestricted, recognizer available + on-device,
language pref + actually used, wake setting/armed, session running,
listen state, engine restart count, last heard, last command, last
result, last error with meaning. Persisted across service death.
**"🧪 Test sunna"** button: listens once, shows exactly what was
heard or the exact error — does not execute the command.
Battery-unrestricted request button (WAKE_LOCK +
REQUEST_IGNORE_BATTERY_OPTIMIZATIONS added; partial wake lock held
during session; screen kept on while session open in app).

Same signing verified (SHA-256 1f08a792…, identical V22/V23),
versionCode 23 / 3.2.0, installs over V22. Permissions verified in APK:
RECORD_AUDIO, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MICROPHONE,
SYSTEM_ALERT_WINDOW, POST_NOTIFICATIONS, VIBRATE, WAKE_LOCK,
REQUEST_IGNORE_BATTERY_OPTIMIZATIONS.

### V23 phone test (iQOO), in order
1. Install V23 over V22 (do not uninstall). Open app.
2. **DIAGNOSTICS card ka screenshot bhejo** (SETUP ke neeche hai).
3. **"🧪 Test sunna" dabao, bolo "YouTube kholo"** — result ka
   screenshot bhejo (suna text ya exact error dikhega).
4. Mic dabao, bolo "YouTube kholo" -> YouTube khulna chahiye.
5. "Arjuna" bolo -> "Haan bolo" -> "Gmail kholo".
6. Diagnostics refresh karke phir screenshot agar kuch atke.
Honest limit: build/signature/manifest verified here; NOT phone-tested.
If Test sunna shows ERROR_NETWORK, phone internet/Google app is the
blocker; ERROR_AUDIO = mic busy/permission; exact code will tell us.
