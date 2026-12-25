# Privacy

Arjun Assistant is built to run on your phone, under your control.

## What stays on your device
- Your commands, tasks, expenses, habits and custom taught commands
  are stored locally on the device.
- Optional API keys (Gemini, Groq, OpenRouter) are encrypted on the
  device. There is no Arjun account and no Arjun server to send
  them to.
- Diagnostics are generated on-device; you choose whether to share
  a screenshot when reporting a bug.

## What uses the internet, and why
Some features are online by nature: web search, weather, news,
cricket scores, translation and the optional cloud brain. Those
requests go to the service that provides the answer, using your own
key where one is needed. Direct local commands (open an app, timer,
torch, calculator, expense entry and similar) do not wait for, or
need, a cloud model.

Speech recognition uses Android's speech services on your phone;
how audio is processed depends on your device and its speech
settings.

## Hard safety rules
- Arjun never enters passwords, OTPs or UPI PINs, and does not read
  password fields.
- Payment, send and delete actions require your confirmation.
- No ads, no tracking SDKs, no third-party analytics dependencies.

## Your control
Revoke any permission at any time in Android Settings; the matching
feature simply stops working. Uninstalling the app removes its
local data.
