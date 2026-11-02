# AutoPowerOff for Android

**AutoPowerOff** is a modern Android application designed to monitor device idle/unused time and automatically trigger a power-off or screen-lock action to conserve battery and protect privacy.

## Features
- **Inactivity Detection with RTC Wakeup**: Tracks when the screen is off or the phone is left untouched, using hardware RTC `AlarmManager` wakeups that run reliably even in Android Deep Sleep / Doze mode.
- **Configurable Idle Timer**: Set auto-off delays (5m, 10m, 15m, 30m, 1h, 2h, or custom).
- **Multiple Turn-Off Modes**:
  - **Root Power-Off**: Clean hardware shutdown via `su` with multi-command fallback (`svc power shutdown`, `/system/bin/svc power shutdown`, `reboot -p`, `setprop sys.powerctl shutdown`, `poweroff`). Includes interactive **"Verify Root"** tool in the UI.
  - **Accessibility Lock & Sleep**: Instant lock & screen shutoff using Android Accessibility Service (Recommended for non-root).
  - **Native Power Menu Trigger**: Brings up the system power dialog automatically.
- **Smart Automations**:
  - **Low Battery Auto-Power-Off**: Automatically turn off the device when battery falls below a selected percentage (5% - 20%).
  - **Scheduled Bedtime Auto-Off**: Configure a designated time of day (e.g., 23:30) to automatically shut down the device.
- **Quick Settings Tile**: 1-tap enable/disable toggle directly from the Android Quick Settings shade.
- **Abort & Warning Countdown**: Visual heads-up notification with audio/vibration options and a configurable cancellation window (15s, 30s, 60s) before powering down.
- **Motion Detection**: Reset inactivity timer when the phone is physically moved or picked up.
- **Charger Protection**: Option to pause the auto-off timer while connected to power.
- **Boot Persistence**: Option to resume monitoring automatically when the device boots.
- **Modern Minimal UI & Icon**: Material 3 circular countdown hero dial, preset chips, and a glowing cyan geometric power icon.

## Project Structure
```
AutoPowerOff/
├── app/
│   ├── src/
│   │   ├── main/
│   │   │   ├── kotlin/com/autopoweroff/app/
│   │   │   │   ├── data/          # AppSettings, PowerOffMode, InactivityMode, SettingsRepository
│   │   │   │   ├── service/       # IdleTrackingService, AutoPowerOffAccessibilityService, AutoPowerOffTileService
│   │   │   │   ├── receiver/      # AlarmReceiver, BootReceiver, ServiceActionReceiver
│   │   │   │   ├── ui/            # Compose UI (MainScreen, MainScreenViewModel, Theme)
│   │   │   │   └── util/          # RootExecutor, PowerActionManager, MotionDetector
│   │   │   ├── res/               # XML configs, layouts, strings, themes
│   │   │   └── AndroidManifest.xml
│   │   ├── test/                  # Unit tests (SettingsRepositoryTest, PowerActionManagerTest, MainScreenViewModelTest)
│   │   └── androidTest/           # Instrumented UI tests (MainScreenTest)
├── README.md
├── dev-log.md
├── context.md
└── CHANGELOG.md
```

## Setup & Building
1. Ensure JDK 21+ and Android SDK (Platform 35/36) are installed.
2. Build via Gradle:
   ```bash
   ./gradlew assembleDebug
   ```
3. Run unit tests:
   ```bash
   ./gradlew test
   ```
4. Output APK location:
   `app/build/outputs/apk/debug/app-debug.apk`

## Usage
1. Open AutoPowerOff and configure desired permissions:
   - **Accessibility Service**: Required for non-root Screen Lock & Power Menu.
   - **Notifications**: Required on Android 13+ to display the warning countdown notification.
   - **Battery Optimization**: Whitelist recommended for continuous background execution.
   - **Root Access**: Optional; only needed for true hardware shutdown.
2. Select your inactivity timeout and turn-off mode.
3. Toggle "AutoPowerOff Enabled" to activate monitoring.
