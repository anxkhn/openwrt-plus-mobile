# OpenWrt+ Mobile

> **Companion Android dialer for [OpenWrt+](https://github.com/anxkhn/openwrt-plus)** · **Website & interactive demo:** [labs.anaskhan.me/openwrt-plus](https://labs.anaskhan.me/openwrt-plus/)

Make and receive unlimited fiber landline calls from your Android phone over home Wi-Fi using a native Google Phone Material You interface, built on the open-source `baresip` SIP engine with zero cloud push dependencies.

<p align="center">
  <img src="assets/mobile-app.png" alt="OpenWrt+ Mobile dark keypad, router connection settings, and light keypad" width="100%" />
</p>

## Download APK

- **Latest Android APK (`arm64-v8a`)**: [Download `openwrt-plus-mobile-v1.3.0-arm64.apk`](https://github.com/anxkhn/openwrt-plus-mobile/releases/latest/download/openwrt-plus-mobile-v1.3.0-arm64.apk)
- **On your OpenWrt+ router LAN**: `http://192.168.1.1:3923/openwrt-phone.apk`

## Features

- **Google Phone Material You UI**: Unified 3-tab layout (**Recents**, **Contacts**, **Keypad**) with persistent bottom navigation, live search bar, rounded-square Dialpad FAB, and dark/light themes.
- **1-Scan QR Connect**: Open the 3-dot menu or Settings -> **Scan QR** and point at your router's `/phone` QR code (`http://192.168.1.1:8080/phone`). Supports both XML provisioning URLs and `sip:user:pass@host:port` QR codes with pure FOSS ZXing (no Google Play Services required; works on GrapheneOS).
- **24/7 Background & Lock-Screen Guard**: Continuous foreground service (`microphone|phoneCall|specialUse`), `PARTIAL_WAKE_LOCK`, `WIFI_MODE_FULL_LOW_LATENCY`, `onTaskRemoved()` auto-restart against aggressive OEM task killers, lock-screen wake (`setShowWhenLocked` + `setTurnScreenOn`), and a 1-tap permission sheet inside Settings and the top bar.
- **Full Google & Device Contacts**: Automatic Android contacts integration, live T9 contact suggestions on the keypad, and smart last-10-digit caller ID matching on incoming and outgoing calls.
- **Full-Screen Call UI**: Caller photo/avatar, live duration timer, 2x3 tonal pill controls (**Mute**, **Keypad** DTMF, **Speaker**, **Hold**, **Record**), and prominent **Answer** / **Decline** / **End call** pills.
- **Automatic `+91` & International Dialing**: Strips formatting from contacts and converts `+91` Indian numbers and international `+<country>` numbers automatically for Asterisk / Airtel IMS.

## Quick Setup

1. Install the APK on your Android phone (Android 9+, `arm64-v8a`).
2. Open **OpenWrt+ Mobile**, tap the shield icon in the search bar (or **Settings -> Permissions**), and grant **Allow All**, **Unrestricted Battery**, and **Full-Screen Lock-Screen Ringing**.
3. Tap **Settings -> Scan QR** (or the 3-dot menu -> **Scan QR to Connect**) and scan the QR code at `http://192.168.1.1:8080/phone`.

## Building from Source

```bash
export ANDROID_HOME=/path/to/android-sdk
gradle assembleRelease
```

The signed release APK is written to `app/build/outputs/apk/release/app-release.apk`.

## Credits & License

Built on [juha-h/baresip-studio](https://github.com/juha-h/baresip-studio) (`libbaresip`, BSD-3-Clause) and [ZXing Android Embedded](https://github.com/journeyapps/zxing-android-embedded) (Apache 2.0). Part of the [OpenWrt+](https://github.com/anxkhn/openwrt-plus) project.
