# LinguaVoice AI 0.1.1 for Android

**[Download the eight-minute trial APK](https://github.com/junyongtio-lab/language/raw/main/download/LinguaVoice_AI_v0.1.1.apk)** · [ZIP fallback](https://github.com/junyongtio-lab/language/raw/main/releases/v0.1.1/LinguaVoice_AI_v0.1.1_APK.zip) · [SHA-256 checksums](SHA256SUMS)

The APK is a debug build for private testing on Android 8.0 or newer. It uses the same package and signing certificate as the 0.1.0 installer in this repository. The [Android App Bundle](LinguaVoice_AI_v0.1.1.aab) is unsigned.

## Timing rules

- The first microphone session or submitted translation starts a single eight-minute allowance. Language selection, gateway setup and typing before that first turn are free.
- The clock uses elapsed time while the activity is resumed. Time between turns, model preparation, playback and settings after first use all count. Switching out of the app pauses the clock. Returning to the app resumes the existing balance.
- At zero, the app stops active recording and speech, cancels pending work, ignores delayed results and disables translation, playback and sample actions. Provider requests already sent may still incur charges.
- The app stores the balance on the device. Normal backgrounding saves the remaining milliseconds. A crash or force stop can consume up to five reserved seconds. There is no daily refill. Clearing app data or performing a clean install starts a new allowance.
- This local trial controls this client only. Keep the gateway token private. Older builds and direct gateway clients are outside the limit. Enforce quotas on the server before granting paid access.

<img src="trial-start.png" width="270" alt="LinguaVoice showing eight minutes available before the first turn">

## Verification

| Check | Result |
| --- | --- |
| Android packaging | Package `com.linguavoice.ai`, version code 2, minimum API 26, target API 36. APK integrity, signing certificate, v2 signature and 16 KB alignment verified. Bundletool validated the unsigned AAB. |
| In-place upgrade | Installed over v0.1.0 and launched on an Android 8.0 x86 emulator. Android retained the original installation timestamp. The installed base APK matched the SHA-256 checksum of the download. |
| Rebuild | Two separate builds of the [source ZIP](LinguaVoice_AI_v0.1.1_Source.zip) produced the same debug APK with the same SDKs and local debug certificate. The ZIP excludes credentials and signing keys. A different certificate changes the file hash. |
| Java | 28 tests passed, including eleven timer tests with a controlled clock. They cover expiry at 480,000 ms, backgrounding, reopening, abrupt termination and invalid balances. |
| Python and HTTPS | 47 backend tests and seven asset tests passed. A loopback HTTPS test verified the real Java client against a simulated provider. |
| Android emulator | All 12 instrumentation tests passed on the final APK. Five conversation tests, two trial tests and five playback tests ran on API 26. |
| Lint | Zero errors. Two compatibility warnings for the platform switch. |

The Android trial tests use the real lifecycle and private storage. One test seeds ten seconds remaining to check expiry during a scripted microphone session and confirm that reopening does not unlock the app. The other checks the initial eight minutes, background pause, activity recreation and relaunch.

The emulator’s legacy Pico speech engine crashed during an initial English voice test. Android reported the failure in the separate `com.svox.pico` process. After an emulator restart the same test passed using the original locale settings. Host audio was disabled, so these tests check completion callbacks rather than pronunciation.

Physical microphone quality, regional accents, live cloud requests and phone playback still require separate checks. See the [phone guide](../../backend/PHONE.md). No changes to the deployed backend are required.
