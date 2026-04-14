# MuteGuard

Aplikacja Android do wyciszania dźwięku i blokowania zmian głośności przez inne aplikacje.

## Funkcje

| Przycisk | Działanie |
|---|---|
| **WYCISZ** | Wycisza wszystkie strumienie audio (muzyka, dzwonek, powiadomienia, alarm) |
| **WYCISZ I ZABLOKUJ** | Wycisza dźwięk oraz uruchamia usługę blokującą zmiany głośności przez inne aplikacje |

### Zachowanie przycisków

- **Wycisz** działa niezależnie – nie zmienia stanu przycisku *Wycisz i Zablokuj*.
- **Wycisz i Zablokuj** po włączeniu:
  - wymusza wyciszenie (przycisk *Wycisz* zostaje zaznaczony),
  - uruchamia usługę działającą w tle, która wykrywa próby zmiany głośności i natychmiast je cofa.
- **Wycisz i Zablokuj** po wyłączeniu przywraca stan wyciszenia sprzed włączenia blokady.
- Odznaczenie przycisku *Wycisz* podczas aktywnej blokady automatycznie wyłącza też blokadę.

## Wymagania

- Android 7.0 (API 24) lub nowszy
- Uprawnienie `MODIFY_AUDIO_SETTINGS` (nadawane automatycznie przy instalacji)
- Uprawnienie `POST_NOTIFICATIONS` (Android 13+, wymagane do wyświetlenia powiadomienia usługi)

## Architektura

```
com.example.muteguard
├── MainActivity.kt          # UI w Jetpack Compose, logika stanów, sterowanie AudioManager
└── VolumeBlockerService.kt  # Usługa pierwszoplanowa (foreground service), BroadcastReceiver
                             # nasłuchujący android.media.VOLUME_CHANGED_ACTION
```

### Jak działa blokada głośności

`VolumeBlockerService` rejestruje dynamiczny `BroadcastReceiver` na zdarzenie systemowe
`android.media.VOLUME_CHANGED_ACTION`. Gdy inna aplikacja (lub użytkownik poprzez klawisze fizyczne)
zmieni głośność na wartość > 0, usługa natychmiast resetuje dany strumień audio z powrotem do 0.
Usługa działa jako `foreground service` i jest widoczna w pasku powiadomień.

## Budowanie projektu

```bash
./gradlew assembleDebug
```

APK znajdziesz w `app/build/outputs/apk/debug/app-debug.apk`.

---

# MuteGuard (English)

Android app for muting audio and blocking volume changes from other applications.

## Features

- **MUTE button** – silences all audio streams (music, ringtone, notifications, alarm).
- **MUTE & BLOCK button** – silences audio and starts a foreground service that monitors and
  resets any volume changes made by other apps or physical keys.

### Button logic

- Toggling **Mute** has no effect on **Mute & Block**.
- Enabling **Mute & Block** also enables mute.
- Disabling **Mute & Block** restores the mute state that was active before blocking started.
- Disabling **Mute** while blocking is active also disables blocking.

## How volume blocking works

`VolumeBlockerService` registers a `BroadcastReceiver` for the system broadcast
`android.media.VOLUME_CHANGED_ACTION`. Whenever another app or the OS changes any audio stream
above 0, the service immediately resets that stream back to 0. The service runs as a foreground
service and displays a persistent notification while active.

## Requirements

- Android 7.0 (API 24) or higher
- `MODIFY_AUDIO_SETTINGS` permission (granted automatically on install)
- `POST_NOTIFICATIONS` permission (Android 13+, required for the service notification)

## Build

```bash
./gradlew assembleDebug
```
