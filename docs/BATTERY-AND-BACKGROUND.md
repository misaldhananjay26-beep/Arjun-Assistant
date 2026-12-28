# Battery and background behaviour

Arjun Assistant must stay useful without quietly draining the phone. This page
records the rules every background feature has to follow.

## Principles

- Listening is the expensive part, so idle listening should use the lightest
  available path and stop cleanly when the user turns it off.
- No background work should retry in a tight loop. Failed restarts back off,
  and repeated failures surface one clear message instead of silent spinning.
- Screen-off wake behaviour differs by device and Android version. The app
  must describe what it can actually do on the current device, never promise
  a fully screen-off wake word it cannot deliver.
- After a reboot, listening may resume only when the user had it enabled and
  the platform allows it; the first screen-on moment should confirm state.

## Checks before release

1. Leave the phone idle with listening on for one hour and note battery use.
2. Turn listening off and confirm no microphone indicator stays active.
3. Reboot with listening enabled and confirm the restored state is honest.
4. Trigger a failed restart (for example by revoking a permission) and check
   the app explains the fix instead of looping.
5. Compare a low-end and a flagship device; record both results in the
   device compatibility matrix.

## Reporting a battery problem

Include the device model, Android version, app version, whether listening
was on, and roughly how much battery was used over what period. Screenshots
of the system battery screen help, but never share passwords or one-time
codes in a report.
