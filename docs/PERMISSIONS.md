# Permissions explained

Every permission Arjun Assistant asks for, and why. Nothing here is
used for ads or tracking.

| Permission | Why it is needed | If you deny it |
|---|---|---|
| Microphone (`RECORD_AUDIO`) | Hear your voice commands and the "Arjuna" wake word | Voice control does not work |
| Display over other apps (`SYSTEM_ALERT_WINDOW`) | The floating glass orb while you use other apps | No orb; use the app screen instead |
| Accessibility (Arjun Controls) | Tap, scroll and type in other apps on your command | In-app control commands do not work |
| Notifications (`POST_NOTIFICATIONS`) | Session status and reminders | No status notifications |
| Foreground service (microphone) | Keep a listening session alive while you speak | Sessions may stop when the app is backgrounded |
| Internet / network state | Search, weather, news, scores, optional cloud brain | Online features fail; local commands still work |
| Vibrate | Small haptic feedback when listening starts/stops | No vibration feedback |
| Wake lock | Keep the screen awake during a session when asked | Screen may sleep mid-session |
| Ignore battery optimizations | Stop OEM battery managers killing listening | Listening may stop after some minutes on strict phones |

## OEM note (iQOO / vivo and similar)
Accessibility may be greyed out for sideloaded apps. Go to
**App info -> menu -> Allow restricted settings**, then enable
Arjun Controls. Also allow **Autostart** and set **Battery:
unrestricted**, or the phone will quietly kill the listener.

## Safety boundary
No permission changes the hard rules: Arjun never enters passwords,
OTPs or UPI PINs, and asks before payment, send or delete actions.
