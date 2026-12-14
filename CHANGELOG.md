# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.2.0] - 2026-12-14
### Added
- **Power Off (No Root)** mode: opens the system power menu and taps "Power off" through the accessibility service, with a lock-screen fallback.
- **Touch activity detection**: taps, scrolls and typing reset the timer in "Screen left on" mode, so the phone is not locked while you read.
- **Pause for music and calls**: the idle action waits while audio plays or a call is active.
- **Bedtime time picker and day selection**, with the next run shown in the app and notification.
- **Snooze 15 min** button on the countdown notification, plus an in-app Cancel button.
- **Custom timeout** (1 minute to 24 hours).
- **Recent activity** history of actions, countdowns, cancellations and failures.
- **Finish setup** banner listing what blocks the chosen action; live permission status for notifications and exact alarms.
- Notification when an automatic action fails, and a "Turn off" button on the monitoring notification.
- Monochrome notification and Quick Settings icon; tile shows the current timeout.
- Monitoring restarts after an app update.
- Signed, R8-minified release build (about 1.4 MB, down from 25 MB).

### Fixed
- Root shutdown ran blocking `su` calls on the main thread (could freeze the app for up to a minute).
- Low-battery protection re-fired on every battery update; it now fires once per discharge.
- Bedtime and low-battery shutdowns skipped the warning countdown; all triggers now use it.
- Bedtime alarm was not scheduled while the screen was on, and the UI always showed 02:00.
- After locking in "Screen off" mode the timer looped forever; it now waits for real activity.
- A heads-up warning that lit the screen could cancel its own countdown.
- Countdown showed time ticking while it was not armed.
- Notification permission row always showed as granted.
- The app asked for Superuser on every resume; root is now only checked when you ask.
- Alarm-started service did not enter the foreground and could be killed.
- Dark mode window flashed white on launch.

## [1.1.0] - 2026-11-02
### Added
- **RTC Alarm Wakeups**: Implemented `AlarmManager.setExactAndAllowWhileIdle(ELAPSED_REALTIME_WAKEUP, ...)` and `AlarmReceiver` with wake lock to guarantee timing execution across Android Doze / Deep Sleep.
- **Root Superuser Verification**: Interactive "Verify Root" button in UI with active prompt trigger (`requestRootAccess()`).
- **Expanded Hardware Shutdown Commands**: Added multi-command fallback cascade (`svc power shutdown`, `/system/bin/svc power shutdown`, `reboot -p`, `setprop sys.powerctl shutdown`, `poweroff`, `reboot poweroff`).
- **Inactivity Mode Selection**: Support for `SCREEN_OFF` vs `ALWAYS` inactivity modes.
- **Low Battery Auto-Power-Off**: Automatic safe shutdown when battery falls below a configurable threshold (5% - 20%).
- **Scheduled Bedtime Auto-Off**: Dedicated daily scheduled time-of-day auto shutdown.
- **Safety Alert Controls**: Independent user toggles for countdown audio alarm and vibration feedback.
- **Quick Settings Tile**: `AutoPowerOffTileService` to toggle auto-off monitoring directly from the Android quick settings shade.
- **Modern Minimal UI**: Redesigned UI with a circular countdown hero dial, animated sweep, preset chips, and expandable automation cards.
- **Modern Minimal App Icon**: Redesigned geometric glowing power ring launcher icon (`ic_launcher_foreground.xml` & `ic_launcher_background.xml`).

### Fixed
- Fixed inactivity timer freezing when screen turns off in deep sleep due to coroutine loop suspension.
- Fixed root command timeouts and process blocking with ProcessBuilder 5s timeout and stdin pipe fallback.

## [1.0.1] - 2026-11-02
### Fixed
- Fixed fatal crash on launch caused by missing `MainScreenViewModel(Application)` constructor in compiled bytecode: added `@JvmOverloads` and explicit `ViewModelProvider.Factory`.
- Simplified `MainActivity` root composition to directly render `MainScreen()`, eliminating Navigation3 initialization failure risks.
- Fixed `AutoPowerOffAccessibilityService` manifest binding configuration by setting `android:exported="true"`.
- Added defensive exception handling across system service queries, battery status receivers, and root checks.

## [1.0.0] - 2026-11-02
### Added
- Complete implementation of `AutoPowerOff` Android application.
- `IdleTrackingService`: Foreground service (Android 14/15 compatible `specialUse` FGS) for background idle monitoring.
- `AutoPowerOffAccessibilityService`: Non-root screen locking via `GLOBAL_ACTION_LOCK_SCREEN` and native power dialog trigger via `GLOBAL_ACTION_POWER_DIALOG`.
- `RootExecutor`: Privileged hardware shutdown execution via `su` command (`svc power shutdown`).
- `MotionDetector`: Accelerometer-based motion sensing to reset timer on physical movement.
- `BootReceiver`: Automatic service startup on device boot.
- `ServiceActionReceiver`: Immediate cancellation from high-priority warning countdown notifications.
- Compose Material 3 UI with Edge-to-Edge compliance (`MainScreen.kt`, `MainScreenViewModel.kt`).
- Comprehensive unit test suite (`SettingsRepositoryTest`, `PowerActionManagerTest`, `MainScreenViewModelTest`).
- Verified debug APK generation via `./gradlew assembleDebug`.
