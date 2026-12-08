# OpenWrt+ Mobile

> **Companion Android dialer for [OpenWrt+](https://github.com/anxkhn/openwrt-plus)** · **Website & demo:** [labs.anaskhan.me/openwrt-plus](https://labs.anaskhan.me/openwrt-plus/)

A simple, accessible Material You phone app modeled directly on modern Google Phone and Google Material 3 design patterns. Built to turn your home fiber landline into a normal, everyday calling experience on Android with rock-solid 24/7 background reliability and zero cloud push dependencies.

<p align="center">
  <img src="assets/mobile-app.png" alt="OpenWrt+ Mobile dark keypad, router connection settings, and light keypad" width="100%" />
</p>

## Download APK

- **Latest Android APK (`arm64-v8a`)**: [Download `openwrt-plus-mobile-v1.3.1-arm64.apk`](https://github.com/anxkhn/openwrt-plus-mobile/releases/latest/download/openwrt-plus-mobile-v1.3.1-arm64.apk)
- **On your OpenWrt+ router LAN**: `http://192.168.1.1:3923/openwrt-phone.apk`

## Design Philosophy & Features

- **Simple, Modern Material You UI**: Designed specifically to feel like a native Google Phone app rather than a complex VoIP engineering tool. Unified 3-tab layout (**Recents**, **Contacts**, **Keypad**) with persistent bottom navigation, crisp search bar, rounded-square Dialpad FAB, dark and light themes, and full TalkBack accessibility.
- **Unified Call Log**: Normalizes `0`-prefixed, `+91`, and raw SIP (`user@192.168.1.1`) numbers into one clean contact identity and groups repeat calls automatically so your Recents list reads like a standard phone app.
- **1-Scan QR Connect**: Open the 3-dot menu or **Settings -> Scan QR** and scan the QR code at `http://192.168.1.1:8080/phone`. Uses pure FOSS ZXing (Apache 2.0, zero Google Play Services, works on GrapheneOS).
- **24/7 Background & Lock-Screen Reliability**: Continuous foreground service (`microphone|phoneCall|specialUse`), `PARTIAL_WAKE_LOCK`, `WIFI_MODE_FULL_LOW_LATENCY`, `onTaskRemoved()` auto-restart against aggressive OEM task killers, full-screen lock-screen wake (`setShowWhenLocked` + `setTurnScreenOn`), and a 1-tap permission sheet.
- **Full Google & Device Contacts**: Automatic Android contacts sync, live keypad contact suggestions, and smart last-10-digit caller ID lookup.
- **Full-Screen Call Screen**: Caller photo/avatar, live `MM:SS` timer, 2x3 tonal pill controls (**Mute**, **Keypad** DTMF, **Speaker**, **Hold**, **Record**), and prominent **Answer** / **Decline** / **End call** pills.
- **Automatic `+91` & International Dialing**: Strips formatting from contacts and normalizes `+91` Indian numbers and international `+<country>` numbers automatically for Asterisk / Airtel IMS.

## Quick Setup

1. Install the APK on your Android phone (Android 9+, `arm64-v8a`).
2. Open **OpenWrt+ Mobile**, tap the shield icon in the search bar (or **Settings -> Permissions**), and grant **Allow All**, **Unrestricted Battery**, and **Full-Screen Lock-Screen Ringing**.
3. Tap **Settings -> Scan QR** (or the 3-dot menu -> **Scan QR to Connect**) and scan the QR code on your router at `http://192.168.1.1:8080/phone`.

## Building from Source

```bash
export ANDROID_HOME=/path/to/android-sdk
gradle assembleRelease
```

The signed release APK is written to `app/build/outputs/apk/release/app-release.apk`.

## Credits & License

Built on [juha-h/baresip-studio](https://github.com/juha-h/baresip-studio) by Juha Heinanen (`libbaresip`, BSD-3-Clause) and [ZXing Android Embedded](https://github.com/journeyapps/zxing-android-embedded) (Apache 2.0). Part of the [OpenWrt+](https://github.com/anxkhn/openwrt-plus) project.
