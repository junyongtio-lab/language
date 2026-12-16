# LinguaVoice AI 0.1.0 verification

**Verdict** — The debug APK installed and ran on Android 8.0. The unsigned release bundle passed structural validation. Suitable for private testing. A live model download failed in this environment. Real microphones, regional speech quality and billable cloud services still require testing.

## Build and package checks

- Reviewed the 20 files in the supplied source project. Replaced the single-sample fallback with a phrasebook and ML Kit routing, separated recognition, playback and networking, and kept Google authentication on the server.
- Clean build with Temurin 17.0.16, Gradle 8.13, Android Gradle Plugin 8.13.2 and Android platform 36. Android SDK Build Tools 35.0.0 and 36.0.0 were installed. Release and debug tasks completed. Gradle reported deprecated APIs, and packaged the prebuilt ML Kit JNI library without stripping.
- Android lint reported zero errors and two warnings about using the framework Switch in Java and XML. Android 8.0 now has a compatible navigation bar. A device-only regex crash was fixed by using Unicode code-point checks for Han text.
- The APK uses package `com.linguavoice.ai`, version code 1, version name 0.1.0, minimum API 26 and target API 36. The packaged ABIs are arm64-v8a, armeabi-v7a, x86 and x86_64. ZIP integrity, Android v2 debug signature and `zipalign -c -P 16 4` passed.
- Installed the APK using ADB on an AOSP Android 8.0 x86 emulator. Verified that the installed base APK hash matched the delivered APK. The main activity returned a successful launch status. The test device used software CPU emulation, a 540 × 960 display and no host audio.
- The release AAB passed ZIP integrity and bundletool 1.18.2 validation. Manifest inspection confirmed the same package, version and SDK levels. The bundle is unsigned. Play submission and Play device review were not attempted.

## Automated results

| Suite | Passed | Failed | Skipped | Coverage |
| --- | ---: | ---: | ---: | --- |
| Python gateway | 29 | 0 | 0 | JSON and HTTP handling, authentication, limits, Cloud request shapes, malformed and oversized data, redacted failures |
| Python assets | 7 | 0 | 0 | Catalog parity, locale fields, priority order, unambiguous phrases, currency and sample |
| JVM | 17 | 0 | 0 | 960 cross-language phrase mappings, punctuation, unrecognised input, locale matching, bounded responses and endpoint safety |
| Android instrumentation | 10 | 0 | 0 | Five conversation and five playback tests on API 26 |

The 63 tests above count each distinct case once. The backend tests also ran in a non-root Python container with the network disabled. A separate loopback HTTPS integration check exercised the real Java client with the Python gateway and a simulated provider. It rejected an untrusted certificate, accepted a test certificate in a private trust store, checked four translation directions, exact audio payload bytes, HTTP 400, 401, 429 and 502, and the quota call count. See the commands in [README.md](README.md).

### Device scenarios

1. Mandarin → English and an English → Mandarin reply verified both output sentences and Malaysian voice locale requests. The next Speak turn used Mandarin again.
2. Cantonese → Malay and a Malay → Cantonese reply verified separate voice tags. Unsupported free-form Cantonese prompted for a gateway.
3. Editing, swapping, replay, disabling automatic playback, sample and clearing passed.
4. Cancellation ignored a stale recognition callback. A subsequent failure restored controls.
5. With speech input unavailable, Reply selected the reverse typing language.
6. A synthetic MP3 completed through Android MediaPlayer from memory. Malformed data failed gracefully, and replacing an in-flight turn suppressed stale callbacks.
7. Unsupported speech locales did not fall back to a default voice. The installed Pico engine completed an English utterance requested with en-MY. The engine can use another English accent.

The conversation suite injects scripted transcripts and captures speech requests. The separate playback suite uses real Android media and TTS APIs. Neither suite measures acoustic recognition, intelligibility or accent quality.

## Live checks and release requirements

- A free-form English → Mandarin request reached ML Kit model preparation. The emulator logged HTTPS connection failures to firebaseinstallations.googleapis.com. The app timed out, retained the sentence and restored the controls. The download, free-form local translation and offline reuse of downloaded models remain unverified.
- No Google Cloud project and tester token were configured. No billable translation or synthesis request was made. Follow [gateway instructions](backend/README.md), run the language discovery check, and test unprepared sentences in both directions. Free-form Cantonese needs the gateway. The 212 choices, 194 candidate translation codes and 60 cloud voice locales describe catalog entries, not proven provider coverage.
- On physical phones, test permissions including denial, microphone start/stop, interruptions, device rotation, headphones, replay and rapid turns in noisy environments. Test Malaysian Mandarin, Cantonese, English and Bahasa Malaysia with native speakers. Verify English and Malay money amounts and Cantonese word choice. Try a missing voice and a revoked token. On Wi-Fi download models, then disable networking and test new sentences in both directions.
- Before public distribution, review privacy, branding and application ID, deploy production authentication and durable quotas, sign using a private upload key and test through a Play track on current Android versions.

The packaged bundle comes from the extracted source archive. The first checkout build differed only in the generated version-control metadata. The debug APK matched across both locations with the same local debug keystore. A different signing key or Git revision can change build hashes.

## SHA-256

```text
cfa92d87e1c5a71902eafdab92fcaf4fe3bdc706e45c8407e781deb7cde96c08  LinguaVoice_AI_v0.1.0.apk
b1f3fbb93f1c2c3a156c7fd0ef3f7f0f9d1785d9716d340eb9cedeab8adbf022  LinguaVoice_AI_v0.1.0.aab
```
