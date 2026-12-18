# LinguaVoice AI for Android

For live translation on your phone, follow the [Google Cloud Shell deployment and phone guide](backend/PHONE.md).

**[Download LinguaVoice AI v0.1.1 for Android (APK, 63.5 MiB)](https://github.com/junyongtio-lab/language/raw/main/download/LinguaVoice_AI_v0.1.1.apk)**

Eight-minute trial for private testing · Android 8.0 or newer · `com.linguavoice.ai`

Open the APK in **Files → Downloads**. If the download does not start, open this page in Chrome or [download the ZIP](https://github.com/junyongtio-lab/language/raw/main/releases/v0.1.1/LinguaVoice_AI_v0.1.1_APK.zip), extract it and tap `LinguaVoice_AI_v0.1.1.apk`. This debug APK can update the v0.1.0 APK from this repository.

[Download folder](download/) · [Trial verification](releases/v0.1.1/README.md) · [Source archive](releases/v0.1.1/LinguaVoice_AI_v0.1.1_Source.zip) · [SHA-256 checksums](releases/v0.1.1/SHA256SUMS) · [Previous release](releases/v0.1.0/)

## Eight-minute trial

Each installation has one shared allowance for voice, typed, sample and phrasebook translations, on device or through the gateway. First-time setup is free. Starting the microphone or submitting a nonempty translation starts the clock. From then on the timer counts foreground time, including time between turns, in dialogs and waiting for models. Switching away pauses it. The remaining time is saved across restarts and updates. Changing the date or time does not refill it.

At zero, the app cancels active work, closes dialogs and locks translation and playback. A request already received by a provider may still be billed. The app reserves up to five seconds of use at a time and returns unused time when paused normally. An abrupt process kill may consume the remainder of that reservation.

The balance lives in private app storage. Uninstalling or clearing data starts a new trial. Older clients, direct calls with a valid token and modified builds can bypass this local limit. Before sharing paid gateway access, enforce per-user authorization and quotas on the server. Keep your private tester token to yourself.

## Try a conversation

1. Install the debug APK on a test phone. Open the language selectors and choose two languages. The first four choices are Mandarin (Malaysia), English (Malaysia), Cantonese (Malaysia) and Bahasa Malaysia.
2. **Speak** listens in the left language. **Reply** listens in the right language. Allow microphone access when requested. Take turns and wait for the translated speech. Tap **Stop** to finish a recording or interrupt playback. The two selectors keep their positions.
3. The transcript is editable. Type in the language shown above the input and tap **Translate**. Swap the selectors to reverse a typed conversation. **Clear** starts a fresh turn from the left. If no recognition service is installed, Speak or Reply selects the typing direction.
4. Try the phrasebook or the train-station sample without a server. For example, use Mandarin → English and say or type 你好，请问这个多少钱？. Reply in English with “It costs twenty ringgit.” For Cantonese → Malay try 請問洗手間喺邊度？.
5. **Play** repeats the translation. The switch controls automatic speech and is remembered. Install appropriate Android voice packs. Speech services may use the internet. If a Malaysian recognition locale is explicitly unavailable, the app can retry a regional alternative. Choose Cantonese (Hong Kong) manually if your recognizer does not support yue-MY.

## Translation and speech coverage

| Route | How it works |
| --- | --- |
| Built-in phrases | 80 short expressions across the four priority languages, plus a sample in 12 languages. Matches ignore common punctuation, spacing and case. Same-code turns retain their original text. |
| On device | Without a gateway, other supported pairs use Google ML Kit. First use may download roughly 30 MB per language. Retry on Wi-Fi and allow storage space. Models persist for reuse. |
| Cloud gateway | Configure an operator-controlled HTTPS gateway in settings for free-form Cantonese and other pairs outside ML Kit. The gateway handles free-form translations when connected. Disconnect with **On device**. |
| Speech output | The app selects a compatible device voice, preferring regional matches. It can request an MP3 from the configured gateway when the device voice fails. Audio stays in memory. |

The 212 selectable regional and language options represent 194 candidate translation codes. Recognition, translation and voice coverage are separate. Provider availability varies by region and language pair. There are 60 distinct configured cloud voice locales. Some selections have no cloud voice. Device and cloud voices can have a different regional accent. ML Kit does not handle Cantonese as Mandarin or guarantee Traditional Chinese output, so the app routes those unsupported targets to the phrasebook or gateway. Model-based quality varies, especially between two non-English languages. See [ML Kit translation limitations](https://developers.google.com/ml-kit/language/translation) and [Google Cloud language support](https://cloud.google.com/translate/docs/languages).

This is turn-based translation with user-selected languages. It is unsuitable for emergencies or certified interpretation.

## Build and test

Use JDK 17, Python 3.11+, OpenSSL 1.1.1+ for the loopback HTTPS test, Android SDK Platform 36, Build Tools 35.0.0 and 36.0.0, and platform-tools. Point ANDROID_HOME to the SDK. The Gradle wrapper verifies the Gradle 8.13 distribution checksum. The Android Gradle plugin is 8.13.2.

```sh
./gradlew :app:assembleDebug :app:bundleRelease :app:testDebugUnitTest :app:lintDebug
python -m unittest discover -s tools -v
python tools/https/check.py
(cd backend && python -m unittest discover -s tests -v)
```

The Android outputs are `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/bundle/release/app-release.aab`. Use `gradlew.bat` on Windows. For the device tests use an API 26+ test device or emulator with an installed English TTS voice.

```sh
adb devices
./gradlew :app:connectedDebugAndroidTest
```

The conversation tests simulate speech input and verify which translated sentence goes to which locale. The playback tests also exercise Android media decoding and an installed English voice. See [v0.1.1 verification](releases/v0.1.1/README.md). Run the [device checklist](TEST_REPORT.md) separately on real phones. GitHub Actions builds both packages, compiles the instrumentation tests and runs the host-side tests.

## Connect a private server

Follow [backend setup and deployment](backend/README.md). Enable Cloud Translation and Text-to-Speech on a billed project, configure server-side Application Default Credentials, verify live coverage and serve the gateway using HTTPS. Enter its URL and a **tester token** in the app. These are session-only settings. Never put a Google API key, service-account file or signing key in the app, Git or chat. The app sends free-form text to a connected gateway. Even built-in phrases may use cloud speech if a compatible phone voice is unavailable.

## Before publication

- Choose the final package ID, verify ownership and branding, review provider attribution rules and complete an accurate privacy policy and Play Data safety form. See [privacy draft](PRIVACY_DRAFT.md).
- Replace shared tester access with short-lived user authentication, enforce durable quotas and abuse controls, and review billing, monitoring, transport and logs.
- Check each advertised language pair, accent, permission flow and voice on physical phones and a current Android release. Include real model downloads and offline reuse, interruptions and poor connectivity.
- Sign a release bundle using a private upload key kept outside this project. Enrol in Play App Signing, confirm current target SDK rules, and complete Play testing and review. The included APK uses a development certificate and the release AAB is unsigned.
