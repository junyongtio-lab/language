# Dialect references and pronunciation credits

The four dialect phrasebooks are a beta feature. A match indicates a shared meaning in this phrasebook. It does not certify how a local speaker would express it. This version uses Roman text for display. Selected Chinese characters and alternate spellings are searchable. The app keeps Hokkien and Teochew separate, including when a device uses a generic Min Nan language tag.

## Hokkien

The 50 Hokkien entries aim at colloquial Malaysian usage, particularly Penang. The informal Roman spellings are reading and typing aids. They do not convey all tones, nasal sounds, pronunciation changes or the differences between northern and southern Malaysian Hokkien. Some Malaysian expressions contain Malay or English loanwords. Written aliases provide extra ways to find a phrase. Confirm the wording with speakers in the target community before publication.

These are original short renderings based on common vocabulary and sentence patterns. The following community materials helped check individual words and informal variants.

- [Penang Hokkien Swadesh words, leechunhoe](https://github.com/leechunhoe/pg-hokkien-database/blob/14287e2d7e71cc9f167c4203b0f3130a397a23d2/vocab/swadesh.csv) for pronouns, demonstratives, questions, negation, food verbs, numbers and place words.
- [Ok Learn Penang Hokkien, 303COM](https://github.com/linggladys/303COMPenangHokkien/tree/534391afc45b342925bea046b2557856c168954b) for variants of everyday speech, mealtimes, ordering and prices.
- [Learn Penang Hokkien](https://github.com/iggifernandes/Learn-Penang-Hokkien/blob/8335bec5aee5bd2778c7f0aaa980f33c90fc947d/index.html) for the early morning greeting and a few local pronoun and place spellings.
- [Penang Hokkien visitor curriculum](https://github.com/SeenPedro/penang-hokkien/tree/e9bee85cdd6c75501a8570e4a36bcd357dd9fdba/app/src/main/java/com/example/data) for regional vocabulary, meal orders and conversational patterns. This is a secondary reference.

Only some whole expressions were directly attested. Others combine familiar words, such as a cup or plate count and the name of a dish. No external audio or artwork was included. No native-speaker review or automatic speech support has been verified.

## Teochew

The app uses plain Roman writing based on Peng'im (Chaozhou romanization), omitting pitch numbers, tone changes and vowel accents. These are approximate reading aids. For example, *Le ho* also occurs as *Lu ho*. Entered aliases cover selected Chinese characters and familiar spellings. The wording draws on Teochew as spoken in Singapore and elsewhere in the diaspora. Pronunciation, vocabulary and spelling vary between families. These drafts still need review by Malaysian Teochew speakers.

### Reference checks

- [KB Seah's heritage speaker guide](https://github.com/kbseah/learn-teochew/tree/HEAD/pages) covers [requests, apologies and thanks](https://github.com/kbseah/learn-teochew/blob/HEAD/pages/politeness.md), [questions about location, prices, time and meals](https://github.com/kbseah/learn-teochew/blob/HEAD/pages/questions.md), [negation](https://github.com/kbseah/learn-teochew/blob/HEAD/pages/negatives.md), [timing and completed actions](https://github.com/kbseah/learn-teochew/blob/HEAD/pages/aspect.md) and [the Teochew Wiktionary index](https://github.com/kbseah/learn-teochew/tree/HEAD/pages/teochew_wiktionary_index). These were consulted for grammatical patterns, lexical forms and regional variation.
- [Mey Ling Taing's Teochew flashcards](https://github.com/meylingtaing/learning-teochew) supplied independent vocabulary checks, including greetings, buying, food, times and locations. Their transcription convention differs from the app's.
- [Teochew G2P dictionaries](https://github.com/p1an-lin-jung/teochew-g2p/tree/HEAD/pypengim/data) supplied cross-checks for characters, compound words and Peng'im spellings.

These are short everyday expressions and combinations assembled for the app. Some are direct equivalents, while others use common wording built from attested vocabulary and grammar. For example *Ce so do di go?* uses the word for toilet followed by the location question pattern. No audio has been copied or verified for redistribution. This material should be offered as a trial phrasebook.

## Hakka

The 60 short Hakka entries use an informal, toneless rendering of HKILANG's spelling conventions. They include colloquial input spellings and traditional and simplified Chinese aliases. For example, **Ngi ho mo** and **Ngi hau mau** both find “How are you?”, and **Sit fan mang** and **Sit bau vui** find “Have you eaten?”. Spelling and speech vary across Hakka communities, including in Malaysia. A Malaysian speaker of the intended variety should check the phrases and pronunciation before publication. The Latin spelling is a reading aid. A single form can have more than one interpretation when written without tone marks.

The [Association for Conservation of Hong Kong Indigenous Languages (HKILANG)](https://github.com/hkilang/TTS/tree/44252c1cec2dac526e65e3294089e5c1af27d8a1/src/res) provides the primary vocabulary and pronunciation references. References include the association's original fieldwork table `raw/lexical_items.csv`, the character table `chars.csv` and the indexed word readings in `hakka_words.csv`. Some processed word readings in that table are computed from characters. Several short sentences were composed for the existing dialogue from vocabulary in the references. Individual words and common spellings were also checked against the [Taiwan Ministry of Education's Dictionary of Frequently Used Taiwan Hakka, through g0v](https://github.com/g0v/moedict-data-hakka). No dictionary definitions, dictionary examples or Taiwan recordings are included.

The 25 clips use [HKILANG synthetic female Hong Kong Hakka speech](https://github.com/hkilang/TTS-audios/tree/97b2a49fffff0ba0093b9051e80178ef3fffe6a5/hakka/female). Each is a complete, unedited MP3 for the corresponding word or phrase from a licensed audio pack. No clips were joined. The index uses the original numbered pronunciation tags. [The MIT license](https://github.com/hkilang/TTS-audios/blob/97b2a49fffff0ba0093b9051e80178ef3fffe6a5/LICENSE) applies to HKILANG's public data and clips. Copyright (c) 2024 香港本土語言保育協會. The APK includes the [full license](app/src/main/assets/dialect_audio/LICENSE.txt) and [clip provenance](app/src/main/assets/dialect_audio/sources.json). All 25 files decoded successfully with FFmpeg, had nonzero audio and lasted 0.79–2.28 seconds. These checks establish audio file integrity. Pronunciation and regional appropriateness still need listening tests.

## Hainanese (海南话, 海南話, Hainam)

The 47 starter phrases use a Singapore community spelling. Only complete phrases translate. Capitalization and final punctuation are optional. The app accepts selected tone-number spellings and Chinese input forms. Roman text is a reading aid. For example, **Dhu hho!** means *Hello!*, **Dia dia.** means *Thank you.*, **Dhu zia bui la vo?** means *Have you eaten?*, and **Ua doi zi?** asks the price.

Short expressions, words and sentence patterns were checked against [YuJie Leong's Hainanese lessons](https://github.com/yujie392-byte/Hainanese/tree/337146a561275e313da08f46de59573c457f014e), notes from the Singapore Hainan Hwee Kuan classes. Lessons 2 and 3 cover time and greetings, 4 and 5 cover prices and shopping, 6 covers dining, 7 covers introductions including Malaysia, 8 covers conversation and 9 covers meals and politeness. The [Hainanese dictionary](https://github.com/Hainanese-Language/hainanese-language.github.io/tree/d12a1bc54aed5184fcf021be0b311d5e947e2df9) served as a second reference for individual words. Its spellings differ for some regions.

Several entries adapt these patterns to the app's existing phrases. For example, *Let's go for tea* uses the invitation pattern for coffee with the word for tea. Other adaptations include language names, short food orders, farewells, and questions about time and prices. A Malaysian Hainanese speaker should review the written forms, naturalness and regional vocabulary before release. Display text omits tone numbers, so pronunciation can be ambiguous. No course pages, dictionary databases or recordings are included.
