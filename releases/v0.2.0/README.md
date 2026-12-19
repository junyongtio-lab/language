# LinguaVoice AI 0.2.0 for Android

**[Download the APK](https://github.com/junyongtio-lab/language/raw/main/download/LinguaVoice_AI_v0.2.0.apk)** · [Download as ZIP](https://github.com/junyongtio-lab/language/raw/main/releases/v0.2.0/LinguaVoice_AI_v0.2.0_APK.zip) · [Source and backend](LinguaVoice_AI_v0.2.0_Source.zip) · [Unsigned AAB](LinguaVoice_AI_v0.2.0.aab) · [Checksums](SHA256SUMS)

This Android 8.0+ debug build is for private testing. Open **Files → Downloads** on your phone, tap the APK and choose **Update** if prompted. It uses the same app ID and signing certificate as v0.1.0 and v0.1.1. An update keeps your remaining trial time.

## Malaysian conversations

Choose the two languages at the top. Tap **Start hands-free** and let the person on the left speak first. The phone translates, plays the result, then listens for the other person. Wait for the listening prompt before speaking. Tap **Stop hands-free** to end. **Speak** and **Reply** remain available for manual turns.

- Choose **Cantonese (Malaysia)** and **Bahasa Malaysia**. Open **Phrasebook** and search for *makan*. Choose **食咗飯未？** to see **Dah makan?**.
- Choose **English (Malaysia)** and **Mandarin (Malaysia)**. Try *Tapau please* or *Can you do RM12.50?*. The app understands selected mixed-language expressions and ringgit prices. Always check the amount before paying.
- Tap **Aa** to increase text and button sizes. Scroll below the translation for **Speak translations aloud**, **Slower speech** and the offline options.
- Use **Offline languages** to prepare supported translation models before your first turn. **Offline only** prevents gateway requests, automatic model downloads and selection of network voices for new turns. Downloading a pack explicitly requires a connection.
- Cantonese offline coverage includes the phrasebook and supported local price expressions. Free-form Cantonese needs the [private gateway](../../backend/PHONE.md) with **Offline only** off. Your existing Cloud Run deployment can be reused. Keep Google credentials on the server and your tester token private.

<img src="upgrade.png" width="240" alt="Home screen after updating, with the remaining trial time"> <img src="phrasebook.png" width="240" alt="Searching makan in the Cantonese and Malay phrasebook"> <img src="offline.png" width="240" alt="Offline Cantonese to Malay result Dah makan">

## Test report

| Check | Result |
| --- | --- |
| Android build | Gradle built the debug APK, test APK and release AAB. Package `com.linguavoice.ai`, version code 3, minimum API 26 and target API 36. Android lint found zero errors and six recommendations about the standard Switch widget. |
| Installer | Android build tools verified the APK v2 signature, matching certificate and 16 KB alignment. ZIP integrity passed. Bundletool validated the unsigned AAB. |
| Update | Android 8.0 x86 emulator, installed over v0.1.1 and then updated to the final build. The original installation time persisted. A partially used balance of 459,512 ms survived the final update exactly. |
| Java | 49 tests passed. Coverage includes speech locale selection, rejection of incompatible voices, all 1,137 alternate wordings, search, Malaysian currency, model requirements and the trial clock. |
| Backend and data | 47 backend and seven data tests passed. Local HTTPS checks exercised the real Java gateway client, a simulated provider, authorization errors, TLS rejection, audio decoding and both directions of the two priority language pairs. |
| Manual check | Searching for a Malay word found the matching Cantonese phrases. Tapping the phrase translated it offline. The language selector now shows Bahasa Malaysia once. |
| Android emulator | 15 tests passed on the final APK, covering manual and hands-free turns, pausing, delayed callbacks, text size, slow playback selection, offline mode, expiry, relaunch and audio playback. The installed base APK and the APK in the download ZIP matched the SHA-256 of the installer. |
| Source rebuild | Rebuilt the APK and AAB from the source ZIP. Every uncompressed APK entry matched. The APK container and overall checksum differed. The AAB differed in version-control metadata and its serialized resource table. Bundletool reported identical resource values. |

The source is also available at [fa187a9](https://github.com/junyongtio-lab/language/commit/fa187a9f69eba3b664157c0ec818c3ea6e4f6b8c). The installer SHA-256 is `f0b48592efb39fe7e1a2e44d18d691f85a804cf4f28cd01a765dc52a4ae40780`.

## What to test on a phone

The conversation tests used scripted speech input and checked the translation and requested voice locale. The emulator also ran the installed English voice and in-memory MP3 player with host audio disabled. No live Google Cloud requests were made for this build.

1. Try both directions of Cantonese ↔ Bahasa Malaysia and Mandarin ↔ English in quiet and busy settings. Listen for correct pronunciation, numbers and names. Android 13+ speech engines can use local vocabulary hints. Engines may ignore them and available accents vary.
2. Check that the microphone stays closed during playback and after Stop. Try pausing the app during a turn. A longer silence can end the session.
3. Download supported text packs and install speech packs on the phone. Repeat in airplane mode. Offline microphone use requires Android 12+ with an installed on-device recognizer for the selected language. If speech is unavailable, use the keyboard or phrasebook.
4. Follow the [phone guide](../../backend/PHONE.md) to test live free-form sentences. Cloud calls may incur charges. The eight-minute trial limits foreground use on this installation. Enforce quotas on the backend before giving customers paid access.

Before Play publication, arrange private upload signing, production authentication, billing controls, privacy review and physical-device testing.
