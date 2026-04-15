# MuteGuard

Android app for muting audio and blocking volume changes from other applications.

## Features

| Button | Action |
|---|---|
| **Mute** | Silences all audio streams (music, ringtone, notifications, alarm) |
| **Mute & Block** | Silences audio and starts a foreground service that prevents other apps from changing the volume |

### Button behaviour

- **Mute** works independently — toggling it has no effect on the **Mute & Block** button.
- Enabling **Mute & Block**:
  - forces mute on (the *Mute* button becomes active),
  - starts a background service that detects any volume increase and immediately resets it to 0.
- Disabling **Mute & Block** restores the mute state that was active before blocking was enabled.
- Disabling **Mute** while blocking is active also stops the blocker.

### Icon states

| Button | Icon | Meaning |
|---|---|---|
| Mute | `speaker` | Sound is active |
| Mute | `speakerMuted` | Sound is muted |
| Mute & Block | `speakerBlock` | Blocker is off |
| Mute & Block | `speakerBlockMuted` | Blocker is active (muted + locked) |

The mute icon syncs automatically with the system volume — if another app or the physical keys raise the volume, the icon updates accordingly.

## Requirements

- Android 7.0 (API 24) or higher
- `MODIFY_AUDIO_SETTINGS` permission (granted automatically on install)
- `POST_NOTIFICATIONS` permission (Android 13+, required to display the foreground service notification)

## Architecture

```
com.example.muteguard
├── MainActivity.kt          # Jetpack Compose UI, state logic, AudioManager control,
│                            # BroadcastReceiver for live volume sync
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

## Build

```bash
./gradlew assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`
