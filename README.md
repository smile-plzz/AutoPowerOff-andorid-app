# AutoPowerOff for Android

AutoPowerOff locks or powers off your phone after a period of inactivity, at bedtime, or when the battery is nearly empty. Every automatic action shows a countdown notification with **Cancel** and **Snooze** first.

## Download
Get the signed APK from the [latest release](https://github.com/smile-plzz/AutoPowerOff-andorid-app/releases/latest). Android 8.0 or newer.

## Features
- **Inactivity timer**: 5 min to 2 h presets or a custom time (1 min to 24 h).
- **Two triggers**
  - *Screen off*: counts down once the screen turns off; waking the phone resets it.
  - *Screen left on*: also counts while the screen is on; taps, scrolling, typing and movement reset it.
- **Four actions**
  - *Lock Screen & Sleep* (no root).
  - *Power Off (No Root)*: opens the power menu and taps "Power off" for you. Works on most phones with English system language; falls back to locking.
  - *Show Power Menu*: only opens the menu.
  - *Root Hardware Shutdown*: clean power-off through `su` (Magisk, KernelSU, APatch).
- **Bedtime**: power off at a set time on chosen days.
- **Low battery**: power off at 3 to 20% to keep a reserve.
- **Smart pauses**: while charging, while music plays or during a call.
- **Countdown warning**: 15 s to 2 min, optional sound and vibration, Cancel and Snooze 15 min.
- **Recent activity** log so you can confirm what ran overnight.
- **Quick Settings tile**, start after reboot, exact Doze-proof alarms.

## Setup
1. Install the APK and open AutoPowerOff.
2. Follow the **Finish setup** card:
   - Turn on **AutoPowerOff Assistant** in Accessibility settings (needed for every action except root).
   - Allow **notifications** so you can see and cancel the countdown.
   - Optional: allow **unrestricted battery** so the phone never stops monitoring.
3. Choose a time, trigger and action, then turn AutoPowerOff on.
4. Use **Test it** to check the action works on your phone.

### Privacy
The accessibility service only performs the lock and power-menu actions and notices that you tapped, scrolled or typed. It does not read, store or send screen content. The app has no internet permission.

## Building
Requires JDK 21 and the Android SDK (platform 36).

```bash
./gradlew testDebugUnitTest assembleDebug   # debug APK + unit tests
./gradlew assembleRelease                    # signed release APK
```

Release signing reads `keystore.properties` in the project root (git-ignored):

```properties
storeFile=/path/to/release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

or the environment variables `AUTOPOWEROFF_KEYSTORE`, `AUTOPOWEROFF_KEYSTORE_PASSWORD`, `AUTOPOWEROFF_KEY_ALIAS` and `AUTOPOWEROFF_KEY_PASSWORD`. Without them the release APK is built unsigned.

## Project structure
```
app/src/main/kotlin/com/autopoweroff/app/
├── data/      AppSettings, modes, SettingsRepository, EventLog
├── domain/    Scheduling (pure, unit-tested rules)
├── service/   IdleTrackingService, accessibility service, Quick Settings tile
├── receiver/  Alarm, boot/update and notification-action receivers
├── ui/        Compose screen, ViewModel, theme
└── util/      PowerActionManager, RootExecutor, MotionDetector
```
