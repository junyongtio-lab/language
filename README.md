# LinguaVoice AI for Android

For live translation on your phone, follow the [Google Cloud Shell deployment and phone guide](backend/PHONE.md).

**[Download LinguaVoice AI v0.3.0 for Android (APK, 64.2 MiB)](https://github.com/junyongtio-lab/language/raw/main/download/LinguaVoice_AI_v0.3.0.apk)**

Eight-minute trial for private testing · Android 8.0 or newer · `com.linguavoice.ai`

Open the APK in **Files → Downloads**. If the download does not start, open this page in Chrome or [download the ZIP](https://github.com/junyongtio-lab/language/raw/main/releases/v0.3.0/LinguaVoice_AI_v0.3.0_APK.zip), extract it and tap `LinguaVoice_AI_v0.3.0.apk`. This debug APK can update the v0.1.0, v0.1.1 and v0.2.0 APKs from this repository. Updating preserves any remaining trial time.

[Download folder](download/) · [Test report and screenshots](releases/v0.3.0/README.md) · [Source archive](releases/v0.3.0/LinguaVoice_AI_v0.3.0_Source.zip) · [SHA-256 checksums](releases/v0.3.0/SHA256SUMS) · [Previous release](releases/v0.2.0/)

## New in 0.3.0 · Chinese dialect phrasebooks

Select **Hokkien**, **Teochew**, **Hakka** or **Hainanese** in either language picker. Choose **English**, **Mandarin**, **Cantonese** or **Bahasa Malaysia** on the other side. The dialects work offline for matching phrases. These pairs use the phrasebook in place of hands-free conversation. The app does not offer open-ended dialect dictation or translation.

| Dialect | Phrases | “Have you eaten?” | Audio included |
| --- | ---: | --- | --- |
| Hokkien (福建話) | 50 | Chiak pa boey? | Add your own |
| Teochew (潮州話) | 53 | Le ziah ba lou bhue? | Add your own |
| Hakka (客家話) | 60 | Sit bau vui? | 25 synthetic Hong Kong Hakka clips |
| Hainanese (海南話) | 47 | Dhu zia bui la vo? | Add your own |

1. Try **English → Hakka** and tap **Phrasebook (60)**. Search for *eaten* and select **Have you eaten?**. Turn on **Speak translations aloud** for automatic audio or tap **Play**. You can also speak the English phrase with a compatible recognizer.
2. Use **Type** on the dialect side, the swap arrows or the phrase list to translate back. Search accepts partial text. To translate, choose a result or enter a full matching phrase. Two dialects can also translate their shared phrases directly.
3. Tap **Add phrase** to save a new expression with its meaning. It works both ways for this pair. Translate into a dialect, then tap **Add pronunciation** to record up to ten seconds with the speaker’s consent. Listen and tap **Save**. This recording will play for that exact wording in that dialect, including when another language is selected on the other side.
4. **My recording** lets you replace or delete a recording. **Remove phrase** removes an added pair. Scroll down to **Erase my phrases and recordings** to delete all your personal entries and clips. This option remains available after trial expiry.

The 210 dialect entries cover 89 distinct meanings and 1,020 alternate inputs. The Roman spellings are informal reading aids. Regional wording and tones need native-speaker review. See [dialect sources and audio credits](DIALECTS.md).

## Eight-minute trial

Each installation has one shared allowance for voice, typed, sample and phrasebook translations, on device or through the gateway. First-time setup is free. Starting the microphone or submitting a nonempty translation starts the clock. From then on the timer counts foreground time, including time between turns, in dialogs and waiting for models. Switching away pauses it. The remaining time is saved across restarts and updates. Changing the date or time does not refill it.

At zero, the app cancels active work, closes dialogs and locks translation and playback. A request already received by a provider may still be billed. The app reserves up to five seconds of use at a time and returns unused time when paused normally. An abrupt process kill may consume the remainder of that reservation.

The balance lives in private app storage. Uninstalling or clearing data starts a new trial. Older clients, direct calls with a valid token and modified builds can bypass this local limit. Before sharing paid gateway access, enforce per-user authorization and quotas on the server. Keep your private tester token to yourself.

## Try a Malaysian conversation

1. Pick the two languages at the top. The first four choices are **Mandarin (Malaysia)**, **English (Malaysia)**, **Cantonese (Malaysia)** and **Bahasa Malaysia**. Language search also accepts names such as 廣東話, 华语 and BM.
2. Tap **Start hands-free** and allow microphone access. The person on the left speaks first. Wait for the translated audio to finish and the listening prompt to change languages before replying. Tap **Stop hands-free** to end. Switching apps, a recognition error or missing audio also stops the loop.
3. For individual turns tap **Speak** for the left language or **Reply** for the right one. To correct the transcript, edit the text and tap **Translate**. Tap **Play** to repeat the audio. **Clear** returns to the left language.
4. Tap **Aa** for larger text and controls. Scroll down for **Speak translations aloud**, **Slower speech** (0.8× where supported) and **Offline only**. Hands-free mode always plays translations aloud.

| Choose | Try saying or typing | Expected text |
| --- | --- | --- |
| Cantonese → Bahasa Malaysia | 食咗飯未？ | Dah makan? |
| English → Bahasa Malaysia | Can pay by QR? | Boleh bayar dengan kod QR? |
| English → Mandarin | Tapau please | 打包。 |
| Bahasa Malaysia → Mandarin | Jumlahnya dua belas ringgit lima puluh sen. | 一共12令吉50仙。 |
| English → Cantonese | Teh tarik kurang manis | 拉茶，唔該少甜。 |

## Prepare for offline use

- While connected to Wi-Fi, choose a pair and open **Offline languages** below the switches. Download missing translation packs and check that the app reports **Ready for offline text**. English needs no separate pack. Download packs before the first turn to avoid using trial time during setup.
- Enable **Offline only** to bypass the gateway and automatic model downloads. For microphone input, Android 12 or newer and an installed on-device recognition language are required. Speech output needs a compatible offline voice. Translation packs and speech packs are separate. You can always type or search **Phrasebook**.
- For Cantonese, use built-in phrases and supported Malaysian ringgit expressions offline. For other Cantonese sentences, turn **Offline only** off and connect your [private gateway](backend/PHONE.md). The existing deployment works with this update.

## Translation and speech coverage

| Route | How it works |
| --- | --- |
| Built-in phrases | 176 expressions and 1,137 alternate wordings across the four priority languages, plus a sample in 12 languages. Search by part of a phrase in either language. Translation requires a complete match. Selected Malaysian price, total and bargaining expressions support variable ringgit and sen amounts. Same-code turns retain their original text. |
| On device | Without a gateway, other supported pairs use Google ML Kit. First use may download roughly 30 MB per language. Retry on Wi-Fi and allow storage space. Models persist for reuse. |
| Cloud gateway | Configure an operator-controlled HTTPS gateway in settings for free-form Cantonese and other pairs outside ML Kit. The gateway handles free-form translations when connected. If a translation request fails, supported pairs can fall back to saved models. Disconnect with **On device**. |
| Speech output | The app prefers a compatible Malaysian voice where available. Android 13+ recognizers can report available locales and accept hints such as DuitNow, KL Sentral and tapau. Recognition engines may ignore these hints. It can request an MP3 from the configured gateway when the device voice fails. Audio stays in memory. |

The app has 216 choices. The 212 original options represent 194 candidate translation codes. The four new dialects use a separate on-device phrasebook and never call the gateway. Recognition, translation and voice coverage are separate. Provider availability varies by region and language pair. There are 60 distinct configured cloud voice locales. Some selections have no cloud voice. Device and cloud voices can have a different regional accent. ML Kit does not handle Cantonese as Mandarin or guarantee Traditional Chinese output, so the app routes those unsupported targets to the phrasebook or gateway. Model-based quality varies, especially between two non-English languages. See [ML Kit translation limitations](https://developers.google.com/ml-kit/language/translation) and [Google Cloud language support](https://cloud.google.com/translate/docs/languages).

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

The conversation tests simulate speech input and verify which translated sentence goes to which locale. The playback tests also exercise Android media decoding and an installed English voice. See [v0.3.0 verification](releases/v0.3.0/README.md). Run the [device checklist](TEST_REPORT.md) separately on real phones. GitHub Actions builds both packages, compiles the instrumentation tests and runs the host-side tests.

## Connect a private server

Follow [backend setup and deployment](backend/README.md). Enable Cloud Translation and Text-to-Speech on a billed project, configure server-side Application Default Credentials, verify live coverage and serve the gateway using HTTPS. Enter its URL and a **tester token** in the app. These are session-only settings. Never put a Google API key, service-account file or signing key in the app, Git or chat. When online translation is enabled, the app sends free-form text to a connected gateway. For pairs outside the four new dialects, built-in phrases may use cloud speech if a compatible phone voice is unavailable.

## Before publication

- Choose the final package ID, verify ownership and branding, review provider attribution rules and complete an accurate privacy policy and Play Data safety form. See [privacy draft](PRIVACY_DRAFT.md).
- Replace shared tester access with short-lived user authentication, enforce durable quotas and abuse controls, and review billing, monitoring, transport and logs.
- Check each advertised language pair, accent, permission flow and voice on physical phones and a current Android release. Include real model downloads and offline reuse, interruptions and poor connectivity.
- Sign a release bundle using a private upload key kept outside this project. Enrol in Play App Signing, confirm current target SDK rules, and complete Play testing and review. The included APK uses a development certificate and the release AAB is unsigned.
