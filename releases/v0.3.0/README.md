# LinguaVoice AI 0.3.0 · Dialect phrasebooks

**[Download Android APK](https://github.com/junyongtio-lab/language/raw/main/download/LinguaVoice_AI_v0.3.0.apk)** · [ZIP fallback](https://github.com/junyongtio-lab/language/raw/main/releases/v0.3.0/LinguaVoice_AI_v0.3.0_APK.zip) · [Source and backend](LinguaVoice_AI_v0.3.0_Source.zip) · [Unsigned Android App Bundle](LinguaVoice_AI_v0.3.0.aab) · [Checksums](SHA256SUMS)

This private test build runs on Android 8.0 and later. Open the downloaded APK and select **Update** if prompted. Updating from 0.2.0 keeps the remaining eight-minute trial. Your existing gateway can be used as before for supported languages. The new dialect pairs run locally without a gateway connection.

## Try the four dialects

Select **English** on the left and a dialect on the right. Tap **Phrasebook**, search for *eaten*, then choose **Have you eaten?**. Use **Play** to repeat a pronunciation where available. Swap directions to try the reverse translation. Phrases also work with **Bahasa Malaysia**, **Cantonese**, **Mandarin** and other dialects that share an entry.

| Dialect | Entries | Alternate inputs | “Have you eaten?” |
| --- | ---: | ---: | --- |
| Hokkien 福建話 | 50 | 251 | Chiak pa boey? |
| Teochew 潮州話 | 53 | 286 | Le ziah ba lou bhue? |
| Hakka 客家話 | 60 | 298 | Sit bau vui? |
| Hainanese 海南話 | 47 | 185 | Dhu zia bui la vo? |

The four phrasebooks cover 89 distinct meanings. Type the whole phrase, select a match or use the microphone on a supported language side. These dialects support text entry and phrase selection. Free-form dialect recognition, translation, speech generation and hands-free conversation remain unavailable. The Roman spellings are approximate. See [language sources and audio credits](../../DIALECTS.md).

There are 25 built-in synthetic Hong Kong Hakka audio clips from [HKILANG](../../app/src/main/assets/dialect_audio/LICENSE.txt). For other entries, tap **Add pronunciation**, obtain the speaker’s consent, record up to ten seconds, listen and save. The phone will use this recording for that exact dialect wording. To change a saved voice, open **My recording**. To add an expression missing from the dictionary, tap **Add phrase** and enter both sides. All user-added entries and recordings are stored privately on the device. Scroll to **Erase my phrases and recordings** to remove them, even after trial expiry.

<img src="languages.png" width="240" alt="All four dialects in the Android language picker"> <img src="search.png" width="240" alt="Searching for eaten in the Hakka phrasebook"> <img src="hakka.png" width="240" alt="English to Hakka translation with the Hong Kong reference voice">

## Verification

| Check | Result |
| --- | --- |
| Android package | Version code 4, package `com.linguavoice.ai`, minimum API 26, target API 36. APK v2 signature, previous signing certificate, ZIP integrity and 16 KB alignment passed. Bundletool validated the unsigned AAB. |
| Installation | Installed in place over 0.2.0 on Android 8.0 x86. Android preserved the installation timestamp. |
| Java | 58 tests passed. Checked every dialect phrase and alias against four priority languages, isolation between dialects, gateway rejection, bidirectional personal entries, recording storage, trial and existing speech behavior. |
| Python and HTTPS | Nine catalog and audio checks and 47 backend tests passed. The loopback HTTPS check passed with a simulated provider. |
| Audio | FFmpeg decoded all 25 Hakka clips. The APK, source ZIP and AAB contain the audio license. The Android test used the real media decoder for the translation “Sit bau vui?”. |
| Lint | No errors. Six recommendations about standard Android switch widgets. |
| Rebuild | Rebuilt from the published source ZIP. The archive checksums differed. All uncompressed APK entries matched except classes3.dex. Its complete dexdump disassembly matched after excluding the input filenames. The rebuilt AAB had different Git metadata and a different serialized resource table with identical values reported by bundletool. |
| Android tests | All 18 tests passed on the final APK after restarting the emulator. The suite covered both dialect directions, playback, recording controls, existing conversations, trial expiry and lifecycle behavior. |
| Distribution | Fetched all four artifacts from GitHub into a separate directory. Each passed its SHA-256 check. The installer in the ZIP matched the standalone APK and the emulator’s installed APK byte for byte. |

The Android 8 emulator ran without hardware acceleration or host audio. During the first round of testing, Android System UI reported a startup stall before installation. The startup command timed out on the cold launch. Android logged that the app displayed after 11.7 seconds on relaunch. The language picker and phrase search were then exercised manually.

The first emulator suite passed 17 of 18 tests on a preliminary build. The separate Android Pico speech service crashed on the English playback test. The same issue occurred when the engine used US English. The final APK keeps the original English voice selection, reuses the built-in dictionary across activity restarts and keeps personal entries separate. After the restart the English playback test completed successfully. Check playback on older phones that use Pico.

The [source commit](https://github.com/junyongtio-lab/language/commit/7687b845ceae68a125a5e335398532b6fa0f0e35) contains the tested changes. The verified APK SHA-256 is `c209a9d4ba7949d99109a6b21d750e9dfd7d90de135f2b1c3fb618dc5821588c`.

## Checks still needed on a phone

- Have Malaysian speakers review the words, tones and regional spellings. The automated checks compare stored translations and voice selection. They cannot judge local naturalness.
- Try the Hakka clips with the volume up. With permission, test recording, previewing, saving and deleting a real voice sample. The emulator used a test audio fixture to check storage and deletion.
- Test the microphone for the supported side of each pair. Live gateway requests and live model downloads were outside this offline release test. The eight-minute trial and the existing cloud setup are unchanged.

The APK is signed for development. Use a private upload key and complete production, privacy and billing checks before Play publication.
