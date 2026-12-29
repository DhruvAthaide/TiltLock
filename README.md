<p align="center">
  <img src="Images/logo.png" alt="" width="120">
</p>

<h1 align="center">TiltLock</h1>

<p align="center">
  <b>An encrypted file vault for Android that you open by tilting your phone.</b>
</p>

<p align="center">
  <a href="LICENSE"><img alt="License" src="https://img.shields.io/github/license/DhruvAthaide/TiltLock"></a>
  <img alt="Android 8.0 or later" src="https://img.shields.io/badge/Android-8.0%2B-3ddc84">
  <a href="https://github.com/DhruvAthaide/TiltLock/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/DhruvAthaide/TiltLock"></a>
</p>

<p align="center">
  <a href="#download">Download</a> ·
  <a href="#how-tilt-detection-works">How it works</a> ·
  <a href="#how-your-data-is-protected">Security</a> ·
  <a href="#build-it-yourself">Build</a> ·
  <a href="#contributing">Contribute</a>
</p>

<p align="center">
  <img src="Images/tilt-unlock.gif" alt="Four tilts, up, left, down and right, unlock the vault and show the files inside" width="300">
  <br>
  <sub>Recorded on an emulator with simulated sensor input and sped up. "Show moves while unlocking" is switched on so you can follow along. It is off by default.</sub>
</p>

No PIN pad and no pattern to smudge onto the glass. You record your own series of tilts, such as up, left, down, right, and that opens your photos, videos and documents. Your fingerprint or device PIN works too.

- **Your files stay on your phone.** The app has no internet permission, and Android backup is turned off.
- **File contents, names and the access log are encrypted.**
- **The source is all here**, under the MIT license.

## Download

**[Get the latest APK from Releases](https://github.com/DhruvAthaide/TiltLock/releases/latest)**

> The published APK is version 1.0. This page describes version 1.1, which is not released yet. To use 1.1 today, [build it from source](#build-it-yourself).

You need Android 8.0 or later and a phone with a gyroscope.

Keep your original files if you try 1.0, because it has no way to export them.

## Screenshots

<p align="center">
  <img src="Images/vault.png" alt="The vault with photos, a video and documents in a grid" width="160">
  <img src="Images/delete-original.png" alt="After an import, the app asks whether to delete the original file" width="160">
  <img src="Images/access-log.png" alt="The access log showing unlocks and one wrong gesture" width="160">
  <img src="Images/settings.png" alt="Settings for tilt sensitivity, gesture, sounds and vibration" width="160">
</p>

<sub>Taken on an emulator with sample files, from a build with screenshot blocking switched off. The app normally blocks screenshots.</sub>

## What you get

**Locking**

- Your own gesture of at least 4 tilts, entered twice to confirm it.
- Fingerprint or device PIN when tilting is not practical. Face unlock works too, but on Android 11 and later only if your phone rates it as strong biometrics.
- After 5 wrong gestures there is a 30 second wait. It doubles with each further failure, up to 30 minutes.
- The vault locks as soon as you leave the app or the screen turns off.
- Screenshots, screen recordings and the Recents preview are blocked.

**Files**

- Import any file, then choose whether to delete the original.
- Browse as a grid or a list. Open a file in another app, export it or delete it.
- An access log records unlocks and wrong gestures, and the vault tells you about failed attempts since your last visit.

**Home screen widget**

Open the vault, or add a file to it, in one tap. The widget never shows file names or previews.

<p align="center">
  <img src="Images/widget.png" alt="The TiltLock home screen widget with a button to add a file" width="280">
</p>

## How tilt detection works

TiltLock reads the angle of the phone from Android's game rotation vector sensor, which combines the gyroscope and accelerometer. It does not matter whether you hold the phone flat or upright, because every tilt is measured from the way you are holding it.

1. Hold still for 0.3 seconds. That pose becomes the resting pose.
2. Tilt more than 25° away from it. The axis that moved most decides between up, down, left and right.
3. Come back to within 10° before the next tilt counts, so the return swing is never read as the opposite direction.
4. If your grip changes, holding still sets a new resting pose.

The sensitivity setting (0.5× to 2.0×) scales those angles, although the return angle never goes below 8°. A half entered gesture is dropped after 5 seconds without a tilt, and a gesture is only judged once it has the full number of moves, so a wrong tilt is never revealed early. The lock screen never shows how long your gesture is.

<p align="center">
  <img src="Images/gesture-setup.png" alt="Recording a gesture: up, left, down, right" width="220">
</p>

The whole detector is a small set of pure functions in [TiltDetector.kt](app/src/main/java/com/dhruvathaide/tiltlock/data/TiltDetector.kt), with [unit tests](app/src/test/java/com/dhruvathaide/tiltlock/data/TiltDetectorTest.kt) that run without a phone.

## How your data is protected

```mermaid
flowchart TD
    file[Your file] -->|AES-256-GCM, 1 MiB segments| sealed[Encrypted file in app storage]
    fileKey[Random key, one per file] --> sealed
    vaultKey[Vault key in the Android Keystore] -->|encrypts| fileKey
```

| Data | Protection |
|------|------------|
| Files | AES-256-GCM in segments, with a separate key for each file. That key is encrypted by the vault key in the Android Keystore. A file that was cut short is rejected. |
| File names, gesture and access log | Encrypted with a second AES-256-GCM key in the Android Keystore. |
| Settings and the wrong attempt counter | Stored as plain values. They contain no file or gesture data. |

Know the limits before you trust it with something important:

- Opening a file writes a decrypted copy to the app cache so that another app can read it. TiltLock removes the copy when you return.
- Exporting a file writes it unencrypted to the place you choose.
- The Keystore keys are not tied to a fingerprint or PIN check. The lock is enforced by the app.
- The keys never leave the device. Uninstalling the app or clearing its data removes the vault for good.
- The app has not had an independent security audit.

Found a weakness? Please [open an issue](https://github.com/DhruvAthaide/TiltLock/issues).

## Build it yourself

You need JDK 17 or 21 and Android SDK 36. For command line builds, set `ANDROID_HOME` to the SDK folder. Android Studio does this for you.

```bash
git clone https://github.com/DhruvAthaide/TiltLock.git
cd TiltLock
sh gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`. You can also open the folder in Android Studio and run the `app` configuration.

> A build of your own is signed with a different key from the published APK, so Android will not install one over the other. **Uninstalling deletes the vault**, so get your files out first. Version 1.0 has no export button, so keep copies of anything you put in it.

Use a real phone to try the gesture. An emulator can fake sensor values, but it cannot tell you how a tilt feels.

```bash
sh gradlew testDebugUnitTest  # unit tests
sh gradlew lintDebug          # lint
```

The encryption and migration tests need a device or an emulator. Gradle runs them on **every connected device** and uninstalls the app afterwards, which deletes the vault. Unplug any phone whose files you care about first.

```bash
sh gradlew connectedDebugAndroidTest
```

On Windows, use `gradlew.bat` in place of `sh gradlew`.

### Finding your way around

Everything lives under `app/src/main/java/com/dhruvathaide/tiltlock/`.

| Folder | What is in it |
|--------|---------------|
| `data/` | Tilt detection, sensors, file storage, gesture, settings and the access log |
| `security/` | Gesture matching, lockout delays and the unlocked session |
| `util/` | Keystore keys and encryption |
| `ui/` | Screens, view models and the widget |

It is Kotlin with XML layouts and Material Components, plus [Tink](https://github.com/tink-crypto/tink-java) for segmented encryption and AndroidX Biometric.

## Contributing

Help is welcome, and several useful jobs need no knowledge of cryptography.

- **Try tilting on your phone.** The detector has mostly been exercised with simulated sensor values. Report your phone model, sensitivity setting and what misfired in an [issue](https://github.com/DhruvAthaide/TiltLock/issues).
- **Test unlock on real hardware**, especially fingerprint and face, and the PIN prompt on Android 9 and 10.
- **Support large screens.** The layouts are designed for portrait phones and have not been tested on tablets or foldables.
- **Translate it.** The app is English only, and its text is in [strings.xml](app/src/main/res/values/strings.xml).
- **Add a light theme.**
- **Tie the vault key to device authentication**, so that the lock is enforced by the Keystore and not only by the app. Open an issue first, because existing vaults have to keep working.
- **Open very large files made by 1.0.** The old format is decrypted in one piece and can run out of memory.

To send a change, fork the repository, work on a branch, run the unit tests and lint, then open a pull request that does one thing.

## Support the project

If you like the idea of a lock you can feel, star the repository. It helps other people find it.

## License

[MIT](LICENSE). Built by [Dhruv Athaide](https://github.com/DhruvAthaide).
