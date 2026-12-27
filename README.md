# Aura — Native Android Voice Agent (Kotlin)

Companion native Android app for **Aura**, built for **Lock Screen icon**, **hands-free `"Hello Aura"` wake-word listening**, **Hindi/Hinglish/English voice replies**, **direct phone calls (`CALL_PHONE`)**, **direct SMS (`SEND_SMS`)**, **WhatsApp deep-links**, and **offline GPS Sunrise/Sunset calculation**.

## Key Features
- **Lock Screen Icon & Voice Overlay:** Foreground microphone service (`AuraWakeService`) displays a `VISIBILITY_PUBLIC` notification with the Aura solar crescent icon right on the lock screen with **Speak** and **Stop** actions.
- **Hands-Free `"Hello Aura"` Wake Word:** Listens continuously for `"Hello Aura"`, `"Hey Aura"`, `"हेलो औरा"`, `"औरा"` while active and wakes `LockScreenVoiceActivity` directly over the lock screen.
- **Direct Call & SMS (with 2.5s cancel safety window):** Matches phonebook contacts (`READ_CONTACTS`) including Hindi↔English family aliases (`मम्मी` ↔ `Mom`, `पापा` ↔ `Dad`, `भाई` ↔ `Bhai`, `दीदी` ↔ `Didi`) or spoken 10-digit numbers. Toggle direct auto-execution on/off in the app.
- **Hindi, Hinglish & English Support:** `hi-IN` speech recognition and `TextToSpeech` voice feedback.
- **Offline Sunrise & Sunset:** Exact NOAA astronomical calculation using last-known GPS coordinates.
- **Auto-start on Reboot:** `BootReceiver` restarts the lock-screen service if enabled.
- **Full Web Dashboard Sync:** Opens `https://aura-agent-689521692088.asia-south1.run.app` for tasks, Google Workspace, travel maps, and AI research.

## Building & Installing
```bash
cd aura-android
gradle assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`

Install on your Android phone:
1. Transfer `app-debug.apk` to your phone (or install via `adb install -r app/build/outputs/apk/debug/app-debug.apk`).
2. Allow **Install unknown apps** for your file manager.
3. Open **Aura**, tap **Grant All Permissions** (Mic, Phone, SMS, Contacts, Location, Notifications).
4. Disable **Battery Optimization** for Aura in phone settings (especially on Xiaomi/Redmi, OnePlus, Vivo, Oppo, Realme, and Samsung) so the lock-screen listener stays alive.
5. Tap **Start “Hello Aura” Service** and lock your phone to see the Aura icon on the lock screen!
