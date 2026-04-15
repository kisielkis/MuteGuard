# Privacy Policy — Mute Guard

*Last updated: April 15, 2025*

---

## 1. Overview

Mute Guard ("the App") is an Android application developed by Marcin Kisielewski ("the Developer").
This Privacy Policy explains what information the App accesses, how it is used, and your rights as a user.

---

## 2. Data Collection

**Mute Guard does not collect, store, transmit, or share any personal data.**

The App does not:

- collect any personally identifiable information
- access contacts, location, camera, microphone, or files
- connect to the internet
- use analytics, advertising, or crash-reporting SDKs
- track usage or behaviour in any form

---

## 3. Permissions Used

The App requests the following Android permissions:

| Permission                         | Purpose                                                                                              |
| ---------------------------------- | ---------------------------------------------------------------------------------------------------- |
| `MODIFY_AUDIO_SETTINGS`          | Required to mute and unmute audio streams on the device                                              |
| `FOREGROUND_SERVICE`             | Required to run the volume-lock service in the foreground                                            |
| `FOREGROUND_SERVICE_SPECIAL_USE` | Required on Android 14+ for foreground services that control system audio                            |
| `POST_NOTIFICATIONS`             | Required on Android 13+ to display the persistent notification shown while the volume lock is active |

All permissions are used solely to provide the core functionality of the App.
No data derived from these permissions is stored or transmitted.

---

## 4. Foreground Service

When the **Mute & Lock** feature is active, the App runs a foreground service
(`VolumeBlockerService`). This service:

- monitors system volume change broadcasts
- resets the volume to 0 if another app or the OS raises it
- displays a persistent notification so the user is always aware it is running

The service stops immediately when the user disables **Mute & Lock** or closes the App.
It does not run at device startup and is never started without explicit user action.

---

## 5. Third-Party Services

Mute Guard does not integrate any third-party SDKs, advertising networks, analytics platforms,
or cloud services. No data is shared with any third party.

---

## 6. Children's Privacy

The App does not collect any data from any user, including children under the age of 13.
It is fully compliant with the Children's Online Privacy Protection Act (COPPA).

---

## 7. Changes to This Policy

If this Privacy Policy changes in the future, the updated version will be published at the same
location with a revised "Last updated" date. Continued use of the App after any change constitutes
acceptance of the updated policy.

---

## 8. Contact

If you have any questions about this Privacy Policy, please contact:

**Marcin Kisielewski**
📧 emkasof@gmail.com

---

*This privacy policy was written for the Mute Guard Android application
published on the Google Play Store.*
