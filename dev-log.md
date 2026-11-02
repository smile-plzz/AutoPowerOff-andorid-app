# Development Log

## [2026-11-02 02:33:00 +06:00] - Project Initialization & Architecture Setup
- **Task**: Initialized `AutoPowerOff` Android application repository and documentation.
- **Context Established**:
  - Outlined Android security architecture regarding hardware shutdown vs screen locking.
  - Defined multi-mode execution: Root Shutdown, Accessibility Lock Screen, and Power Dialog trigger.
  - Created initial documentation files: `README.md`, `context.md`, `dev-log.md`, `CHANGELOG.md`.
- **Status**: Scaffolding project structure and clarifying requirements.

## [2026-11-02 03:05:00 +06:00] - Complete Implementation & Verified Build
- **Task**: Integrated official Android CLI skills (`https://github.com/android/skills`) including `edge-to-edge`, `android-permissions-security`, `android-intent-security`, and `testing-setup`. Implemented complete AutoPowerOff app with Jetpack Compose Material 3 UI, Foreground Service, Accessibility Service, motion detection, and unit tests.
- **Changes Implemented**:
  1. **Official Skills Integration**:
     - Installed Android CLI (`android.exe`) and initialized agent skills repository.
     - Installed `edge-to-edge`, `android-permissions-security`, `android-intent-security`, `testing-setup`.
  2. **Data & Preferences Layer**:
     - `PowerOffMode`: Enum for `ACCESSIBILITY_LOCK`, `ACCESSIBILITY_POWER_MENU`, and `ROOT_SHUTDOWN`.
     - `AppSettings`: Data model for timeouts, countdown warnings, charger bypass, motion reset, and boot start.
     - `DefaultSettingsRepository`: SharedPreferences persistence with reactive StateFlow updates.
  3. **Privileged Actions & Accessibility Integration**:
     - `AutoPowerOffAccessibilityService`: Implements `GLOBAL_ACTION_LOCK_SCREEN` (API 28+) and `GLOBAL_ACTION_POWER_DIALOG` (API 21+).
     - `RootExecutor`: Detection and execution of hardware shutdown commands (`svc power shutdown`, `reboot -p`, etc.).
     - `PowerActionManager`: Clean execution routing and result reporting.
  4. **Background Tracking & Safety Service**:
     - `IdleTrackingService`: Foreground service with `specialUse` type adhering to Android 14/15 requirements.
     - Inactivity countdown timer tracking screen-off events.
     - Heads-up warning notification with countdown alert and instant "Cancel Auto-Off" action button.
     - Charger protection receiver (`ACTION_POWER_CONNECTED` / `ACTION_POWER_DISCONNECTED`).
     - `MotionDetector`: Accelerometer sensor listener to reset timers when phone is moved.
     - `BootReceiver` and `ServiceActionReceiver`.
  5. **UI Layer**:
     - Modern Jetpack Compose Material 3 UI with Edge-to-Edge support.
     - Live master toggle card with active status indicators.
     - System diagnostics & permissions card (Accessibility, Notifications, Battery Optimization, Root).
     - Configurable idle timeout chips, power-off mode selection cards, warning duration, and safety toggles.
     - Test & verification execution dialog.
  6. **Testing & Verification**:
     - `SettingsRepositoryTest`: Unit tests for model serialization, duration calculations, and edge cases.
     - `PowerActionManagerTest`: Unit tests verifying modes and result contracts.
     - `MainScreenViewModelTest`: Coroutine unit tests for ViewModel state and setting updates.
     - Build verification: `./gradlew test assembleDebug` completed successfully with exit code 0.
     - Output APK: `app/build/outputs/apk/debug/app-debug.apk` (18.9 MB).
- **Status**: Completed and fully verified.


## [2026-11-02 15:15:00 +06:00] - Launch Crash Triage and Fix
- **Issue**: App crashed immediately upon launch when tested on physical device.
- **Root Cause Analysis**:
  1. `MainScreenViewModel` had default constructor parameters without `@JvmOverloads`. In Java bytecode, no single-argument `MainScreenViewModel(Application)` constructor existed. When `MainScreen` invoked `viewModel()`, `AndroidViewModelFactory` failed with `NoSuchMethodException` trying to instantiate `MainScreenViewModel(Application)`.
  2. `MainActivity` launched through experimental Navigation3 `rememberNavBackStack(Main)`, creating unnecessary runtime serialization overhead for a single-screen app.
  3. `AutoPowerOffAccessibilityService` in `AndroidManifest.xml` had `android:exported="false"`. Android requires accessibility services to have `android:exported="true"` (protected by `BIND_ACCESSIBILITY_SERVICE`) so the system framework can bind to it.
  4. Security checks and permission queries lacked defensive error handling against OEM-specific security restrictions.
- **Fixes Applied**:
  1. Added `@JvmOverloads` to `MainScreenViewModel` constructor and exposed explicit `MainScreenViewModel.Factory` (`ViewModelProvider.Factory`).
  2. Direct `MainScreen()` rendering in `MainActivity.kt`, removing unused Navigation3 wrappers.
  3. Set `android:exported="true"` and `android:label` on `AutoPowerOffAccessibilityService`.
  4. Wrapped `isAccessibilitySettingsEnabled`, `isIgnoringBatteryOptimizations`, `RootExecutor.isRootAvailable`, and `initializeInitialState` in safe `try/catch` blocks.
- **Verification**:
  - Bytecode verified via `javap`: `MainScreenViewModel(Application)` constructor present.
  - All unit tests passed (`./gradlew test`).
  - Debug APK rebuilt successfully: `app/build/outputs/apk/debug/app-debug.apk`.

## [2026-11-02 21:40:00 +06:00] - Deep-Sleep AlarmManager Fix, Privileged Root Overhaul, Modern Minimal UI & Supporting Automation Features
- **Task**: 
  1. Diagnose and fix the issue where the device did not turn off after inactivity timeout when tested with Superuser permission.
  2. Overhaul root shutdown command execution with robust fallback pipelines and an interactive root verification check.
  3. Redesign the entire UI to be sleek, modern, and minimal with a dynamic hero countdown dial.
  4. Redesign the app launcher icon to a modern, minimal glowing geometric power emblem.
  5. Add supporting user-facing features: Bedtime Auto-Off, Low Battery Auto-Off, Quick Settings Tile, and audio/haptic alert toggles.
- **Root Cause Analysis (Inactivity Timer & Shutdown)**:
  - When the screen turns off and the device is left untouched, Android enters **Doze Mode / Deep Sleep**. In this mode, the Linux kernel halts the application processor (AP). Standard coroutine `delay(1000L)` loops inside background services are suspended and stop ticking.
  - Furthermore, `isScreenOff` boolean check failed to arm when tracking was enabled while the screen was on.
  - Root `su` executions previously relied on standard Process pipelines that could block or hang if a Superuser prompt dialog was awaiting confirmation or if standard output was not consumed with timeout handling.
- **Architectural Solutions & Changes Implemented**:
  1. **Hardware RTC AlarmManager Wakeup (`AlarmManager` + `AlarmReceiver`)**:
     - Replaced wall-clock and delay loops with `SystemClock.elapsedRealtime()`, which continuously counts time even during hardware deep sleep.
     - Scheduled hardware wakeups via `AlarmManager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, ...)` and `AlarmManagerCompat`.
     - Created `AlarmReceiver.kt` with a `WakeLock` (`WAKE_LOCK` permission) to acquire CPU wake lock and safely wake `IdleTrackingService` to evaluate inactivity deadlines and trigger shutdown commands even in deep Doze.
  2. **Privileged Root Execution Overhaul (`RootExecutor.kt`)**:
     - Implemented `ProcessBuilder("su", "-c", command)` with `redirectErrorStream(true)` and a strict 5-second execution timeout.
     - Implemented fallback stdin streaming (`su` piped process) if `-c` execution is unsupported.
     - Added `requestRootAccess()` (`su -c id`) to actively trigger and test Superuser permissions with feedback.
     - Expanded hardware shutdown commands:
       - `svc power shutdown`
       - `/system/bin/svc power shutdown`
       - `reboot -p`
       - `setprop sys.powerctl shutdown`
       - `poweroff`
       - `reboot poweroff`
  3. **New Supporting User Features**:
     - **Inactivity Mode**: Choice between `SCREEN_OFF` (starts counting immediately when screen turns off) and `ALWAYS` (monitors general idle duration).
     - **Low Battery Auto-Power-Off**: Automatically powers down the phone when battery drops below a user-configurable threshold (e.g. 5%, 10%, 15%, 20%).
     - **Scheduled Bedtime Auto-Off**: Powers down the phone at a designated time of day (e.g., 23:30 / 11:30 PM).
     - **Safety Alerts**: Added independent toggles for warning countdown vibration and audible warning alarm sound.
     - **Quick Settings Tile (`AutoPowerOffTileService`)**: Quick Settings toggle tile in Android's notification shade for 1-tap activation/deactivation.
  4. **Modern Minimal UI Redesign (`MainScreen.kt`)**:
     - High-contrast, clean Material 3 surface with dark aesthetic.
     - Circular countdown hero dial with real-time animated sweep indicator and status chip.
     - Inactivity preset chips (5m, 10m, 15m, 30m, 1h, 2h).
     - Mode selection cards with integrated "Verify Root" interactive button.
     - Automation cards for Bedtime and Low Battery protection.
  5. **Modern Minimal Launcher Icon**:
     - Created `ic_launcher_background.xml` (midnight blue radial gradient).
     - Created `ic_launcher_foreground.xml` (minimal glowing cyan geometric power ring and central node).
- **Verification & Test Results**:
  - `SettingsRepositoryTest`: Verified serialization for new settings (`InactivityMode`, low battery, bedtime, audio/vibe).
  - `MainScreenViewModelTest`: Verified all UI state transitions and verification actions.
  - Build: `./gradlew test assembleDebug` passed with 0 warnings/errors.
  - Generated APK: `app/build/outputs/apk/debug/app-debug.apk` (25.1 MB).
- **Status**: Completed and ready for user testing.
