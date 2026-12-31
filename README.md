# DNS Automate

An Android app to automate DNS switching per app — featuring **Dual-Engine** support (**Private DNS Auto-Switcher via Shizuku** and **Local Per-App DNS VPN**), **Universal DNS lock**, **Battery Optimization & Keep-Awake guide**, **Quick Settings tile**, **Live DNS Query & Switch Log**, and **JSON Import/Export**.

## Features

- **Dual Switching Modes**
  - **Mode A — Private DNS Auto-Switcher (Shizuku / `WRITE_SECURE_SETTINGS`)**: Watches the foreground app via a privacy-minimal `AccessibilityService` (`canRetrieveWindowContent="false"`) and switches Android's system Private DNS (`off`, `opportunistic`, or `hostname`). Keeps Android's single VPN slot free.
  - **Mode B — Local Per-App DNS VPN (`VpnService`)**: DNS-only local tunnel (virtual resolver `10.111.222.1/32` & optional IPv6 `fd00:111:222::1/128`) routing each app's DNS queries to its assigned resolver (**Plain UDP**, **DoT**, or **DoH**) with zero root/ADB/Shizuku needed.
- **Per-App Rules & Universal DNS Lock**
  - Example: WhatsApp → **Automatic (System Default)**, YouTube → **AdGuard DNS**, Chrome → **NextDNS** (`<id>.dns.nextdns.io`).
  - Toggle **Per-App Auto Switching OFF** to keep a single **Universal DNS** applied to all apps.
  - Optionally apply your selected Universal DNS automatically when stopping automation or VPN.
- **Mandatory Shizuku Setup + ADB Fallback**
  - Built-in Shizuku `UserService` (`IShizukuShellService`) grants `WRITE_SECURE_SETTINGS` in one tap on-device using Wireless Debugging (no PC or root required).
  - Manual ADB fallback command:
    ```bash
    adb shell pm grant dev.bonhomiefela.dnsautomate android.permission.WRITE_SECURE_SETTINGS
    ```
- **Battery Optimization & Keep-Awake Guide**
  - Requests exemption from Android Doze (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`).
  - Manufacturer-specific keep-awake steps (Xiaomi/MIUI/HyperOS, Samsung OneUI, OnePlus/OxygenOS, Oppo/Realme, Vivo/iQOO, Stock Android).
- **Live DNS Query & Switch Log**: Real-time stream of VPN DNS queries (app, domain, record type, resolver, latency) and Private DNS switches.
- **Quick Settings Tile**: Pause/resume automation directly from the notification shade.
- **JSON Import / Export**: Back up and restore all profiles, per-app rules, and settings via Android's document picker.

## Important Warnings Before Enabling

1. **Brief Network Loss During Switches**: While automatically switching DNS (especially in Private DNS mode), internet access may be unavailable for a few seconds as Android re-validates and resolves with the new DNS server.
2. **Cached DNS Records May Persist**: Domains already cached by the system or apps can continue resolving through your previous DNS service even after switching apps until their TTL expires.
3. **Strict Private DNS / Browser DoH**: In Local VPN mode, Android's strict Private DNS hostname mode or built-in browser Secure DNS can bypass port-53 interception. Set system Private DNS to Automatic/Off when using VPN mode.

## Privacy & Permissions

- **Zero telemetry / 100% local**: No analytics, accounts, or cloud sync.
- **`QUERY_ALL_PACKAGES`**: Allows listing all installed applications and resolving UIDs in VPN mode without prompting for extra access.
- **`AccessibilityService`**: Configured strictly with `TYPE_WINDOW_STATE_CHANGED` and `canRetrieveWindowContent="false"`. Never reads screen content, text, or keystrokes.
- **`WRITE_SECURE_SETTINGS`**: Only used for Mode A Private DNS switching; granted explicitly by the user via Shizuku or ADB.

## Building

Requirements: JDK 17+, Android SDK Platform 35 & Build-Tools 35.

```bash
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew assembleDebug
```

Debug APK output: `app/build/outputs/apk/debug/app-debug.apk`.
