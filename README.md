# MuteGuard

Android app for muting audio and blocking volume changes from other applications.

https://play.google.com/store/apps/details?id=com.muteguard&hl=en_IE

## Features

| Button | Action |
|---|---|
| **Mute** | Silences all audio streams (music, ringtone, notifications, alarm) |
| **Mute & Block** | Silences audio and starts a foreground service that prevents other apps from changing the volume |
| **Timer Mute** | Opens a time picker, then mutes and blocks volume for the selected duration |

### Button behaviour

- **Mute** works independently — toggling it has no effect on the **Mute & Block** button.
- Enabling **Mute & Block**:
  - forces mute on,
  - starts a background service that detects any volume increase and immediately resets it to 0.
- Disabling **Mute & Block** restores the original volume (saved before muting).
- **Timer Mute** mutes and blocks for a user-defined period (0–14 hours, 0–60 minutes). A countdown is shown below the button. Tapping the button again cancels the timer and restores the volume.

### Volume restore

Original volume levels are saved globally on first mute and restored in full when unmuting (regardless of which button triggered the mute). Saved volumes persist across app restarts via `SharedPreferences`.

### Button visibility

| State | Mute visible | Mute & Block visible | Timer Mute visible |
|---|---|---|---|
| Idle | ✓ | ✓ | ✓ |
| Mute & Block active | — | ✓ | — |
| Timer Mute active | — | — | ✓ (with countdown) |

### Icon states

| Button | Icon | Meaning |
|---|---|---|
| Mute | `speaker` | Sound is active |
| Mute | `speakerMuted` | Sound is muted |
| Mute & Block | `speakerBlock` | Blocker is off |
| Mute & Block | `speakerBlockMuted` | Blocker is active |
| Timer Mute | `speakerTime` | Timer is inactive |
| Timer Mute | `speakerTimeMuted` | Timer is running |

The mute icon syncs automatically with the system volume — if another app or the physical keys change the volume, the icon updates accordingly.

### Timer time picker

- Sliders for hours (0–14) and minutes (0–60, default 30).
- **Zapamiętaj stan** checkbox (default: off) — when enabled, saves the selected hours, minutes and checkbox state to `SharedPreferences`. The next time the time picker is opened the values are restored. Unchecking clears the saved settings.
- Timer state (including remaining time) survives process kill — on next app launch the countdown resumes from the correct position.

## Requirements

- Android 7.0 (API 24) or higher
- `MODIFY_AUDIO_SETTINGS` permission (granted automatically on install)
- `POST_NOTIFICATIONS` permission (Android 13+, required to display the foreground service notification)

## Architecture

```
com.muteguard
├── MainActivity.kt          # Jetpack Compose UI, state logic, AudioManager control,
│                            # BroadcastReceiver for live volume sync, CountDownTimer
└── VolumeBlockerService.kt  # Foreground service with BroadcastReceiver listening for
                             # android.media.VOLUME_CHANGED_ACTION
```

### How volume blocking works

`VolumeBlockerService` registers a dynamic `BroadcastReceiver` for the system broadcast
`android.media.VOLUME_CHANGED_ACTION`. Whenever another app or the OS raises any audio stream
above 0, the service immediately resets that stream back to 0. The service runs as a foreground
service and shows a persistent notification while active.

### How volume sync works

`MainActivity` registers its own `BroadcastReceiver` for `VOLUME_CHANGED_ACTION` and also
observes the `ON_RESUME` lifecycle event. Both update the mute icon based on the current
`STREAM_MUSIC` volume — the most reliable single indicator of whether media audio is active.

### How timer mute works

The selected duration is converted to an absolute end timestamp (`timerEndTimeMs`) stored via
`rememberSaveable`. A `CountDownTimer` counts down to zero, then calls `stopTimedMute()` which
unmutes, stops the service and resets all state. If the process is killed while the timer is
running, `DisposableEffect` restarts the service and resumes the countdown from the remaining
time on next app launch.

## Build

```bash
./gradlew assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`
