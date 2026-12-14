# SmartTrackpad 0.3 — Bluetooth service revision

Based on the existing SmartTrackpad 0.2 project. Same package ID and UI/gesture/layout code. This is source, not a compiled APK.

## Reference APK inspection
The user-supplied APK has package io.appground.blek, version 6.26.5. Its manifest declares separate ClassicHidService and BleHidService, both connectedDevice foreground services, and the DEX contains classic BluetoothHidDevice.registerApp and QoS settings calls. It also declares Bluetooth scan, advertise and connect permissions. Static inspection cannot establish which transport was used in the successful physical test. This revision independently implements classic HID with a connected-device foreground service; it does not copy the proprietary app or implement BLE HID-over-GATT.

## Changes
- HID profile ownership moved from Activity to HidService; foreground notification during connection/pairing.
- Explicit outgoing best-effort QoS, bounded registration attempts, timeout handling, status logging.
- Standard keyboard LED output report added; handles host report requests.
- Original dotted trackpad, floating buttons, gestures and settings preserved.
- Gradle wrapper and Windows build launcher included. Target SDK remains 32; compile SDK 35.

## Build
Open this folder in Android Studio with JDK 17 and Android SDK Platform 35 / Build Tools 35.0.0 installed. Alternatively, after installing those prerequisites, run Build_APK_Windows.bat. The first build needs internet to download Gradle and dependencies. GitHub Actions workflow remains available.
APK output: app/build/outputs/apk/debug/app-debug.apk.

## Test
Force stop the other Bluetooth mouse app; remove the old tablet pairing on Windows and PC pairing on tablet. Open SmartTrackpad and grant Nearby devices. Wait for HID ready. In Settings > Connect / pair laptop > Pair new PC, allow discoverability. On Windows add the tablet as a Bluetooth device while SmartTrackpad is active. Test cursor and clicks. If registration fails, capture the status text; adb logcat -s SmartTrackpadHID can provide more detail. No Windows receiver is required for classic HID.

## Validation limitations
APK inspection, Java parser checks and archive integrity checks are local static tests. Android SDK compilation and physical Bluetooth tests have not been completed in this environment. No guarantee of successful pairing or boot-protocol compatibility. If the reference app used BLE rather than classic HID, a separate BLE implementation may be needed.
