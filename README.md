# TiltLock

An Android file vault that you open by tilting your phone.

TiltLock keeps photos, videos and documents encrypted inside the app. You open the vault with a sequence of tilts that you record yourself, such as left, right, up, down. Your fingerprint or device PIN works too.

## What it does

### Locking
- Record a gesture of at least 4 tilts and confirm it by repeating it.
- Use your fingerprint, face or device PIN when tilting is not practical.
- Five wrong gestures start a wait of 30 seconds. The wait doubles with each further failure, up to 30 minutes.
- The vault locks as soon as you leave the app or the screen turns off.
- Screens in the app are blocked from screenshots, screen recordings and the Recents preview.

### Files
- Import any file through the system file picker, then choose whether to delete the original.
- View files in grid or list layout, open them in another app, export them or delete them.
- Add a file straight from the home screen widget. The widget shows no file names or previews.

### Access log
- Lists when the vault was opened and when a wrong gesture was entered.
- Keeps the latest 50 entries of each kind.

## How your data is protected

| Data | Protection |
|------|------------|
| Files | AES-256-GCM in segments, with a separate key for each file. That key is encrypted by the vault key in the Android Keystore. |
| File names, gesture and access log | Encrypted with a second AES-256-GCM key in the Android Keystore. |
| Settings and the wrong attempt counter | Stored as plain values. They contain no file or gesture data. |

The app has no internet permission, and Android backup is turned off.

Things to know:
- Opening a file writes a decrypted copy to the app cache so that another app can read it. TiltLock removes the copy when you return.
- Exporting a file writes it unencrypted to the place you choose.
- The Keystore keys are not tied to a fingerprint or PIN check. The lock is enforced by the app.
- The keys never leave the device. Uninstalling the app or clearing its data removes the vault for good.

## Requirements

- Android 8.0 (API 26) or later
- A gyroscope

## Building

1. Clone the repository.
   ```bash
   git clone https://github.com/DhruvAthaide/TiltLock.git
   ```
2. Open it in an Android Studio version that supports Android Gradle plugin 8.10, with Android SDK 36 installed.
3. Run the `app` configuration on a phone. The emulator can report sensor values, but tilting a real phone is the only good test of the gesture.

Unit tests run with `./gradlew testDebugUnitTest`. Device tests are in `app/src/androidTest`.

## Built with

- Kotlin, coroutines and AndroidX lifecycle
- Android Keystore and Tink for encryption
- AndroidX Biometric
- Material Components with XML layouts

## Contributing

Fork the repository, make your change on a branch and open a pull request.

## License

MIT. See [LICENSE](LICENSE).

Built by [Dhruv Athaide](https://github.com/DhruvAthaide).
