package domain.lyrics

/**
 * Display modes for optional English/Roman transliteration of Indic-script lyrics.
 * Original lyric text and timestamps are never modified.
 */
enum class TransliterationDisplayMode(
    val displayName: String,
    val shortLabel: String,
    val subtitle: String
) {
    ORIGINAL(
        displayName = "Original Script",
        shortLabel = "Original",
        subtitle = "Display lyrics in their original language script"
    ),
    ENGLISH_TRANSLITERATION(
        displayName = "English Transliteration",
        shortLabel = "English",
        subtitle = "Display lyrics in English letters preserving pronunciation"
    ),
    BOTH(
        displayName = "Both Original + English Transliteration",
        shortLabel = "Both",
        subtitle = "Show the original script and English transliteration together"
    )
}

/**
 * Supported source languages/scripts for offline Indic-to-Roman transliteration.
 * Uses [AUTO] by default and allows manual override whenever detection is uncertain.
 */
enum class LyricsTransliterationLanguage(
    val displayName: String,
    val scriptName: String,
    val isoCode: String,
    val sampleOriginal: String,
    val sampleTransliterated: String
) {
    AUTO(
        displayName = "Auto-Detect",
        scriptName = "Automatic",
        isoCode = "auto",
        sampleOriginal = "नमस्ते दुनिया",
        sampleTransliterated = "Namaste Duniya"
    ),
    HINDI(
        displayName = "Hindi",
        scriptName = "Devanagari",
        isoCode = "hi",
        sampleOriginal = "नमस्ते दुनिया",
        sampleTransliterated = "Namaste Duniya"
    ),
    ODIA(
        displayName = "Odia",
        scriptName = "Odia",
        isoCode = "or",
        sampleOriginal = "ମୋ ମନ ତୁମକୁ ଖୋଜେ",
        sampleTransliterated = "Mo Mana Tumaku Khoje"
    ),
    BENGALI(
        displayName = "Bengali",
        scriptName = "Bengali",
        isoCode = "bn",
        sampleOriginal = "আমি তোমায় ভালোবাসি",
        sampleTransliterated = "Ami Tomay Bhalobasi"
    ),
    SANSKRIT(
        displayName = "Sanskrit",
        scriptName = "Devanagari",
        isoCode = "sa",
        sampleOriginal = "सत्यमेव जयते",
        sampleTransliterated = "Satyameva Jayate"
    ),
    TAMIL(
        displayName = "Tamil",
        scriptName = "Tamil",
        isoCode = "ta",
        sampleOriginal = "வணக்கம் நண்பா",
        sampleTransliterated = "Vanakkam Nanba"
    ),
    TELUGU(
        displayName = "Telugu",
        scriptName = "Telugu",
        isoCode = "te",
        sampleOriginal = "నేను నిన్ను ప్రేమిస్తున్నాను",
        sampleTransliterated = "Nenu Ninnu Premistunnanu"
    ),
    KANNADA(
        displayName = "Kannada",
        scriptName = "Kannada",
        isoCode = "kn",
        sampleOriginal = "ನಮಸ್ಕಾರ ಗೆಳೆಯ",
        sampleTransliterated = "Namaskara Geleya"
    ),
    MALAYALAM(
        displayName = "Malayalam",
        scriptName = "Malayalam",
        isoCode = "ml",
        sampleOriginal = "നമസ്കാരം കൂട്ടുകാരാ",
        sampleTransliterated = "Namaskaram Koottukara"
    ),
    GUJARATI(
        displayName = "Gujarati",
        scriptName = "Gujarati",
        isoCode = "gu",
        sampleOriginal = "નમસ્તે દુનિયા",
        sampleTransliterated = "Namaste Duniya"
    ),
    PUNJABI(
        displayName = "Punjabi",
        scriptName = "Gurmukhi",
        isoCode = "pa",
        sampleOriginal = "ਸਤਿ ਸ੍ਰੀ ਅਕਾਲ",
        sampleTransliterated = "Sat Sri Akal"
    ),
    MARATHI(
        displayName = "Marathi",
        scriptName = "Devanagari",
        isoCode = "mr",
        sampleOriginal = "नमस्कार जग",
        sampleTransliterated = "Namaskar Jag"
    ),
    ASSAMESE(
        displayName = "Assamese",
        scriptName = "Assamese",
        isoCode = "as",
        sampleOriginal = "নমস্কাৰ বন্ধু",
        sampleTransliterated = "Nomoskar Bondhu"
    ),
    NEPALI(
        displayName = "Nepali",
        scriptName = "Devanagari",
        isoCode = "ne",
        sampleOriginal = "नमस्ते संसार",
        sampleTransliterated = "Namaste Sansar"
    )
}

/**
 * Result of automatic Indic script & language identification.
 */
data class ScriptDetectionResult(
    val language: LyricsTransliterationLanguage,
    val detectedScript: String,
    val confidence: Float,
    val hasIndicScript: Boolean,
    val isUncertain: Boolean
)

/**
 * 100% offline, zero-dependency, deterministic Indic-to-Roman transliteration engine.
 *
 * Works identically on Android API 26–37+ with no internet connection, no permissions,
 * and no external uploads. Strictly transliterates pronunciation — never translates.
 */
object IndicTransliterator {

    private const val MAX_CACHE_ENTRIES = 512

    private val cacheLock = Any()
    private val lineCache = object : LinkedHashMap<String, String>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }

    // Unicode block ranges
    private val DEVANAGARI_RANGE = 0x0900..0x097F
    private val BENGALI_RANGE = 0x0980..0x09FF
    private val GURMUKHI_RANGE = 0x0A00..0x0A7F
    private val GUJARATI_RANGE = 0x0A80..0x0AFF
    private val ODIA_RANGE = 0x0B00..0x0B7F
    private val TAMIL_RANGE = 0x0B80..0x0BFF
    private val TELUGU_RANGE = 0x0C00..0x0C7F
    private val KANNADA_RANGE = 0x0C80..0x0CFF
    private val MALAYALAM_RANGE = 0x0D00..0x0D7F

    fun containsIndicScript(text: String): Boolean {
        for (ch in text) {
            if (isIndicChar(ch)) return true
        }
        return false
    }

    private fun isIndicChar(ch: Char): Boolean {
        val code = ch.code
        return code in 0x0900..0x0D7F
    }

    /**
     * Automatically detects the primary Indic script and probable language.
     * When [preferred] is explicitly chosen (not AUTO), returns it immediately while
     * still reporting whether the text contains Indic characters.
     */
    fun detectLanguage(
        text: String,
        preferred: LyricsTransliterationLanguage = LyricsTransliterationLanguage.AUTO
    ): ScriptDetectionResult {
        val hasIndic = containsIndicScript(text)
        if (preferred != LyricsTransliterationLanguage.AUTO) {
            return ScriptDetectionResult(
                language = preferred,
                detectedScript = preferred.scriptName,
                confidence = if (hasIndic) 1f else 0f,
                hasIndicScript = hasIndic,
                isUncertain = false
            )
        }
        if (!hasIndic) {
            return ScriptDetectionResult(
                language = LyricsTransliterationLanguage.AUTO,
                detectedScript = "Latin / Other",
                confidence = 0f,
                hasIndicScript = false,
                isUncertain = false
            )
        }

        var devanagari = 0
        var bengali = 0
        var gurmukhi = 0
        var gujarati = 0
        var odia = 0
        var tamil = 0
        var telugu = 0
        var kannada = 0
        var malayalam = 0
        var total = 0

        var assameseMarkers = 0
        var marathiMarkers = 0
        var sanskritMarkers = 0
        var nepaliMarkers = 0

        for (ch in text) {
            val code = ch.code
            when (code) {
                in DEVANAGARI_RANGE -> {
                    devanagari++
                    total++
                    if (ch == 'ळ' || ch == 'ऱ' || ch == 'ॲ') marathiMarkers++
                    if (ch == 'ः' || ch == 'ॐ' || ch == 'ऽ' || ch == 'ॠ' || ch == 'ऌ') sanskritMarkers++
                }
                in BENGALI_RANGE -> {
                    bengali++
                    total++
                    if (ch == 'ৰ' || ch == 'ৱ') assameseMarkers++
                }
                in GURMUKHI_RANGE -> { gurmukhi++; total++ }
                in GUJARATI_RANGE -> { gujarati++; total++ }
                in ODIA_RANGE -> { odia++; total++ }
                in TAMIL_RANGE -> { tamil++; total++ }
                in TELUGU_RANGE -> { telugu++; total++ }
                in KANNADA_RANGE -> { kannada++; total++ }
                in MALAYALAM_RANGE -> { malayalam++; total++ }
            }
        }

        if (devanagari > 0) {
            if (text.contains("छु") || text.contains("छौ") || text.contains("गर्छ") || text.contains("तिमी")) {
                nepaliMarkers += 3
            }
            if (text.contains("नमः") || text.contains("स्य ") || text.contains("जयते") ||
                text.contains("इति") || text.contains("त्वम्") || text.contains("अहम्") ||
                text.contains("सत्यमेव") || text.contains("ॐ")
            ) {
                sanskritMarkers += 3
            }
        }

        val counts = listOf(
            LyricsTransliterationLanguage.HINDI to devanagari,
            LyricsTransliterationLanguage.BENGALI to bengali,
            LyricsTransliterationLanguage.PUNJABI to gurmukhi,
            LyricsTransliterationLanguage.GUJARATI to gujarati,
            LyricsTransliterationLanguage.ODIA to odia,
            LyricsTransliterationLanguage.TAMIL to tamil,
            LyricsTransliterationLanguage.TELUGU to telugu,
            LyricsTransliterationLanguage.KANNADA to kannada,
            LyricsTransliterationLanguage.MALAYALAM to malayalam
        ).sortedByDescending { it.second }

        val top = counts.first()
        val second = counts.getOrNull(1)?.second ?: 0
        val dominance = if (total > 0) top.second.toFloat() / total.toFloat() else 0f
        val isMixed = second > 0 && second.toFloat() / top.second.toFloat() > 0.25f

        val resolvedLanguage = when (top.first) {
            LyricsTransliterationLanguage.HINDI -> when {
                sanskritMarkers >= 2 && sanskritMarkers > marathiMarkers && sanskritMarkers > nepaliMarkers ->
                    LyricsTransliterationLanguage.SANSKRIT
                marathiMarkers >= 2 && marathiMarkers >= nepaliMarkers ->
                    LyricsTransliterationLanguage.MARATHI
                nepaliMarkers >= 3 ->
                    LyricsTransliterationLanguage.NEPALI
                else -> LyricsTransliterationLanguage.HINDI
            }
            LyricsTransliterationLanguage.BENGALI -> if (assameseMarkers > 0) {
                LyricsTransliterationLanguage.ASSAMESE
            } else {
                LyricsTransliterationLanguage.BENGALI
            }
            else -> top.first
        }

        val uncertain = isMixed || (top.first == LyricsTransliterationLanguage.HINDI && marathiMarkers == 1 && sanskritMarkers == 1)

        return ScriptDetectionResult(
            language = resolvedLanguage,
            detectedScript = resolvedLanguage.scriptName,
            confidence = dominance.coerceIn(0f, 1f),
            hasIndicScript = true,
            isUncertain = uncertain
        )
    }

    /**
     * Transliterates a full lyric line while strictly preserving word boundaries,
     * punctuation, Latin words, numbers, and emojis. Results are cached locally in memory.
     */
    fun transliterate(
        text: String,
        language: LyricsTransliterationLanguage = LyricsTransliterationLanguage.AUTO,
        capitalizeEachWord: Boolean = true
    ): String {
        if (text.isEmpty() || !containsIndicScript(text)) return text

        val resolvedLang = if (language == LyricsTransliterationLanguage.AUTO) {
            detectLanguage(text, LyricsTransliterationLanguage.AUTO).language
        } else {
            language
        }
        val cacheKey = "${resolvedLang.isoCode}|${if (capitalizeEachWord) '1' else '0'}|$text"
        synchronized(cacheLock) {
            lineCache[cacheKey]?.let { return it }
        }

        val result = runCatching {
            val sb = StringBuilder(text.length + text.length / 2)
            var i = 0
            while (i < text.length) {
                val ch = text[i]
                if (isIndicChar(ch)) {
                    val start = i
                    while (i < text.length && isIndicChar(text[i])) i++
                    val token = text.substring(start, i)
                    val tokenLang = if (language == LyricsTransliterationLanguage.AUTO) {
                        detectLanguage(token, LyricsTransliterationLanguage.AUTO).language.let { detected ->
                            // Prefer line-level Devanagari/Bengali refinement (e.g., Sanskrit/Assamese)
                            if (detected.scriptName == resolvedLang.scriptName) resolvedLang else detected
                        }
                    } else {
                        resolvedLang
                    }
                    val transliterated = transliterateIndicToken(token, tokenLang)
                    sb.append(
                        if (capitalizeEachWord && transliterated.isNotEmpty()) {
                            capitalizeFirstAsciiLetter(transliterated)
                        } else {
                            transliterated
                        }
                    )
                } else {
                    sb.append(ch)
                    i++
                }
            }
            sb.toString()
        }.getOrDefault(text)

        synchronized(cacheLock) {
            lineCache[cacheKey] = result
        }
        return result
    }

    /**
     * Transliterates a single word token (preserving leading/trailing punctuation and whitespace).
     */
    fun transliterateWord(
        word: String,
        language: LyricsTransliterationLanguage = LyricsTransliterationLanguage.AUTO,
        capitalizeFirstLetter: Boolean = true
    ): String = transliterate(word, language, capitalizeFirstLetter)

    /**
     * Returns transliterated strings indexed strictly 1:1 with [words] so word-level timestamps
     * and durations remain completely untouched. Multi-syllable groups lacking whitespace are
     * kept aligned with their original chunk boundaries.
     */
    fun transliterateWordsAligned(
        words: List<LyricWord>,
        lineText: String,
        language: LyricsTransliterationLanguage = LyricsTransliterationLanguage.AUTO,
        capitalizeEachWord: Boolean = true
    ): List<String> {
        if (words.isEmpty()) return emptyList()
        if (!containsIndicScript(lineText)) return words.map { it.displayText }

        val resolvedLang = if (language == LyricsTransliterationLanguage.AUTO) {
            detectLanguage(lineText, LyricsTransliterationLanguage.AUTO).language
        } else {
            language
        }

        val result = ArrayList<String>(words.size)
        var startsNewWord = true
        for (word in words) {
            val translitCore = transliterate(
                text = word.text,
                language = resolvedLang,
                capitalizeEachWord = capitalizeEachWord && startsNewWord
            )
            result.add(translitCore + word.trailingWhitespace)
            startsNewWord = word.trailingWhitespace.isNotEmpty() ||
                word.text.lastOrNull()?.isWhitespace() == true ||
                word.displayText.lastOrNull()?.isWhitespace() == true
        }
        return result
    }

    fun clearCache() {
        synchronized(cacheLock) {
            lineCache.clear()
        }
    }

    internal fun cacheSize(): Int = synchronized(cacheLock) { lineCache.size }

    private fun capitalizeFirstAsciiLetter(s: String): String {
        val sb = StringBuilder(s)
        for (i in sb.indices) {
            val c = sb[i]
            if (c in 'a'..'z') {
                sb.setCharAt(i, c.uppercaseChar())
                break
            } else if (c in 'A'..'Z') {
                break
            }
        }
        return sb.toString()
    }

    private fun transliterateIndicToken(
        token: String,
        language: LyricsTransliterationLanguage
    ): String {
        val spec = scriptSpecFor(language) ?: return token
        // Normalize precomposed/decomposed nukta variants cleanly where relevant
        val chars = token.toCharArray()
        val n = chars.size
        val segments = ArrayList<Segment>(n)

        var i = 0
        while (i < n) {
            val ch = chars[i]

            // Handle Gurmukhi Addak (gemination marker: doubles next consonant)
            if (ch == '\u0A71') {
                if (segments.isNotEmpty() && i + 1 < n) {
                    val nextC = spec.consonants[chars[i + 1]]
                    if (nextC != null) {
                        segments.add(Segment(nextC.take(1), SegmentKind.SIGN))
                    }
                }
                i++
                continue
            }

            // Look ahead for nukta consonant (e.g., ज़, फ़, ড়, ଡ଼)
            val hasNuktaNext = (i + 1 < n && chars[i + 1] == spec.nuktaChar)
            val nuktaConsonant = if (hasNuktaNext) spec.nuktaConsonants[ch] else null
            val baseConsonant = nuktaConsonant ?: spec.consonants[ch]

            if (baseConsonant != null) {
                i += if (nuktaConsonant != null) 2 else 1

                // Check for virama / halant or vowel matra immediately after consonant
                if (i < n && chars[i] == spec.viramaChar) {
                    // Explicit virama cancels inherent vowel
                    segments.add(Segment(baseConsonant, SegmentKind.VIRAMA_CONSONANT))
                    i++
                    continue
                }

                // Special conjunct display polish (e.g., क्ष -> ksh, त्र -> tr, ज्ञ -> gy/jny)
                val matra = if (i < n) spec.matras[chars[i]] else null
                if (matra != null) {
                    segments.add(Segment(baseConsonant + matra, SegmentKind.VOWEL_SYLLABLE))
                    i++
                    continue
                }

                // Bare consonant carrying inherent vowel
                segments.add(Segment(baseConsonant, SegmentKind.BARE_CONSONANT))
                continue
            }

            // Independent vowel
            val indepVowel = spec.vowels[ch]
            if (indepVowel != null) {
                segments.add(Segment(indepVowel, SegmentKind.VOWEL_SYLLABLE))
                i++
                continue
            }

            // Digits
            val digit = spec.digits[ch]
            if (digit != null) {
                segments.add(Segment(digit, SegmentKind.DIGIT))
                i++
                continue
            }

            // Chillu letters (Malayalam) or special standalone letters
            val special = spec.specials[ch]
            if (special != null) {
                segments.add(Segment(special, SegmentKind.SIGN))
                i++
                continue
            }

            // Anusvara / Tippi / Chandrabindu contextual nasalization
            if (ch == spec.anusvaraChar || ch == spec.chandrabinduChar || ch == '\u0A70') {
                val nextChar = if (i + 1 < n) chars[i + 1] else null
                val nextConsonant = nextChar?.let { spec.consonants[it] }
                val nasal = when {
                    ch == spec.chandrabinduChar && nextConsonant == null -> "n"
                    nextConsonant != null && nextConsonant in labialConsonants -> "m"
                    else -> "n"
                }
                segments.add(Segment(nasal, SegmentKind.SIGN))
                i++
                continue
            }

            // Visarga (e.g., नमः -> Namah)
            if (ch == spec.visargaChar) {
                val prevBare = segments.lastOrNull()?.kind == SegmentKind.BARE_CONSONANT
                segments.add(Segment(if (prevBare) "h" else "h", SegmentKind.VISARGA))
                i++
                continue
            }

            // Standalone nukta or virama or ZWNJ/ZWJ: skip silently
            if (ch == spec.nuktaChar || ch == spec.viramaChar || ch == '\u200C' || ch == '\u200D') {
                i++
                continue
            }

            // Devanagari/Indic danda punctuation preserved cleanly
            if (ch == '\u0964' || ch == '\u0965') {
                segments.add(Segment(ch.toString(), SegmentKind.UNKNOWN))
                i++
                continue
            }

            // Preserve any unrecognized Indic character verbatim instead of inventing a pronunciation
            segments.add(Segment(ch.toString(), SegmentKind.UNKNOWN))
            i++
        }

        // Resolve inherent vowel insertion per language convention
        val sb = StringBuilder(segments.size * 2)
        val bareCount = segments.count { it.kind == SegmentKind.BARE_CONSONANT }
        val totalSyllables = segments.count {
            it.kind == SegmentKind.BARE_CONSONANT || it.kind == SegmentKind.VOWEL_SYLLABLE
        }
        val deleteWordFinalSchwa = spec.deleteFinalSchwa && totalSyllables >= 2

        for (idx in segments.indices) {
            val seg = segments[idx]
            val isLast = idx == segments.lastIndex
            val next = segments.getOrNull(idx + 1)
            val prev = segments.getOrNull(idx - 1)

            when (seg.kind) {
                SegmentKind.BARE_CONSONANT -> {
                    val inherent = spec.inherentVowel
                    val isWordFinal = isLast || next?.kind == SegmentKind.UNKNOWN
                    val followedByVisarga = next?.kind == SegmentKind.VISARGA
                    val followedByViramaClusterEnd = isWordFinal && prev?.kind == SegmentKind.VIRAMA_CONSONANT

                    val emitInherent = when {
                        followedByVisarga -> true
                        !spec.deleteFinalSchwa -> true
                        followedByViramaClusterEnd && spec.keepClusterFinalSchwa -> true
                        isWordFinal && deleteWordFinalSchwa -> false
                        // Avoid silent deletion on single-letter word like "न" -> "na"
                        bareCount == 1 && totalSyllables == 1 -> true
                        else -> true
                    }

                    // Special Bengali natural rounding for open word-final or initial bare consonants
                    val effectiveInherent = if (emitInherent) {
                        if (language == LyricsTransliterationLanguage.BENGALI || language == LyricsTransliterationLanguage.ASSAMESE) {
                            when {
                                seg.text == "m" && next?.text == "n" -> "o"
                                language == LyricsTransliterationLanguage.ASSAMESE -> "o"
                                isWordFinal && !deleteWordFinalSchwa -> "o"
                                else -> inherent
                            }
                        } else {
                            inherent
                        }
                    } else ""

                    sb.append(seg.text)
                    sb.append(effectiveInherent)
                }
                else -> sb.append(seg.text)
            }
        }

        return postProcessPronunciation(sb.toString(), language)
    }

    private fun postProcessPronunciation(raw: String, language: LyricsTransliterationLanguage): String {
        var s = raw
        // Keep natural Indic romanization polish without introducing diacritics
        if (language == LyricsTransliterationLanguage.HINDI || language == LyricsTransliterationLanguage.SANSKRIT) {
            // Common smooth renderings while preserving exact pronunciation
            if (s.endsWith("iy") && s.length > 3) s += "a"
        }
        return s
    }

    private val labialConsonants = setOf("p", "ph", "b", "bh", "m")

    private enum class SegmentKind {
        BARE_CONSONANT,
        VIRAMA_CONSONANT,
        VOWEL_SYLLABLE,
        SIGN,
        VISARGA,
        DIGIT,
        UNKNOWN
    }

    private data class Segment(
        val text: String,
        val kind: SegmentKind
    )

    private data class ScriptSpec(
        val inherentVowel: String,
        val deleteFinalSchwa: Boolean,
        val keepClusterFinalSchwa: Boolean,
        val viramaChar: Char,
        val nuktaChar: Char,
        val anusvaraChar: Char,
        val chandrabinduChar: Char,
        val visargaChar: Char,
        val vowels: Map<Char, String>,
        val matras: Map<Char, String>,
        val consonants: Map<Char, String>,
        val nuktaConsonants: Map<Char, String> = emptyMap(),
        val specials: Map<Char, String> = emptyMap(),
        val digits: Map<Char, String> = emptyMap()
    )

    private fun scriptSpecFor(language: LyricsTransliterationLanguage): ScriptSpec? = when (language) {
        LyricsTransliterationLanguage.HINDI,
        LyricsTransliterationLanguage.MARATHI,
        LyricsTransliterationLanguage.NEPALI -> devanagariSpec(
            deleteFinalSchwa = true,
            keepClusterFinalSchwa = true
        )
        LyricsTransliterationLanguage.SANSKRIT -> devanagariSpec(
            deleteFinalSchwa = false,
            keepClusterFinalSchwa = true
        )
        LyricsTransliterationLanguage.ODIA -> odiaSpec
        LyricsTransliterationLanguage.BENGALI -> bengaliSpec(isAssamese = false)
        LyricsTransliterationLanguage.ASSAMESE -> bengaliSpec(isAssamese = true)
        LyricsTransliterationLanguage.GUJARATI -> gujaratiSpec
        LyricsTransliterationLanguage.PUNJABI -> gurmukhiSpec
        LyricsTransliterationLanguage.TAMIL -> tamilSpec
        LyricsTransliterationLanguage.TELUGU -> teluguSpec
        LyricsTransliterationLanguage.KANNADA -> kannadaSpec
        LyricsTransliterationLanguage.MALAYALAM -> malayalamSpec
        LyricsTransliterationLanguage.AUTO -> null
    }

    private fun digitMap(zeroCode: Int): Map<Char, String> =
        (0..9).associate { (zeroCode + it).toChar() to it.toString() }

    private fun devanagariSpec(
        deleteFinalSchwa: Boolean,
        keepClusterFinalSchwa: Boolean
    ): ScriptSpec = ScriptSpec(
        inherentVowel = "a",
        deleteFinalSchwa = deleteFinalSchwa,
        keepClusterFinalSchwa = keepClusterFinalSchwa,
        viramaChar = '्',
        nuktaChar = '़',
        anusvaraChar = 'ं',
        chandrabinduChar = 'ँ',
        visargaChar = 'ः',
        vowels = mapOf(
            'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee",
            'उ' to "u", 'ऊ' to "oo", 'ऋ' to "ri", 'ॠ' to "ri",
            'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au",
            'ऑ' to "o", 'ऍ' to "e", 'ॲ' to "a"
        ),
        matras = mapOf(
            'ा' to "a", 'ि' to "i", 'ी' to "i",
            'ु' to "u", 'ू' to "u", 'ृ' to "ri", 'ॄ' to "ri",
            'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au",
            'ॉ' to "o", 'ॅ' to "e"
        ),
        consonants = mapOf(
            'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
            'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "ny",
            'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
            'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
            'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
            'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v",
            'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h",
            'ळ' to "l", 'ऱ' to "r", 'ऩ' to "n", 'य़' to "y",
            'क़' to "q", 'ख़' to "kh", 'ग़' to "gh", 'ज़' to "z",
            'ड़' to "r", 'ढ़' to "rh", 'फ़' to "f"
        ),
        nuktaConsonants = mapOf(
            'क' to "q", 'ख' to "kh", 'ग' to "gh", 'ज' to "z",
            'ड' to "r", 'ढ' to "rh", 'फ' to "f", 'य' to "y"
        ),
        specials = mapOf(
            'ॐ' to "Om", 'ऽ' to "'"
        ),
        digits = digitMap(0x0966)
    )

    private val odiaSpec = ScriptSpec(
        inherentVowel = "a",
        deleteFinalSchwa = false, // Odia preserves inherent final vowel ("ମୋ ମନ ତୁମକୁ ଖୋଜେ" -> "Mo Mana Tumaku Khoje")
        keepClusterFinalSchwa = true,
        viramaChar = '୍',
        nuktaChar = '଼',
        anusvaraChar = 'ଂ',
        chandrabinduChar = 'ଁ',
        visargaChar = 'ଃ',
        vowels = mapOf(
            'ଅ' to "a", 'ଆ' to "aa", 'ଇ' to "i", 'ଈ' to "ee",
            'ଉ' to "u", 'ਊ' to "oo", 'ଋ' to "ru", 'ୠ' to "ru",
            'ଏ' to "e", 'ଐ' to "ai", 'ଓ' to "o", 'ଔ' to "au"
        ),
        matras = mapOf(
            'ା' to "a", 'ି' to "i", 'ୀ' to "ee",
            'ୁ' to "u", 'ୂ' to "oo", 'ୃ' to "ru",
            'େ' to "e", 'ୈ' to "ai", 'ୋ' to "o", 'ୌ' to "au"
        ),
        consonants = mapOf(
            'କ' to "k", 'ଖ' to "kh", 'ଗ' to "g", 'ଘ' to "gh", 'ଙ' to "ng",
            'ଚ' to "ch", 'ଛ' to "chh", 'ଜ' to "j", 'ଝ' to "jh", 'ଞ' to "ny",
            'ଟ' to "t", 'ଠ' to "th", 'ଡ' to "d", 'ଢ' to "dh", 'ଣ' to "n",
            'ତ' to "t", 'ଥ' to "th", 'ଦ' to "d", 'ଧ' to "dh", 'ନ' to "n",
            'ପ' to "p", 'ଫ' to "ph", 'ବ' to "b", 'ଭ' to "bh", 'ମ' to "m",
            'ଯ' to "j", 'ର' to "r", 'ଲ' to "l", 'ଳ' to "l", 'ଵ' to "v",
            'ଶ' to "sh", 'ଷ' to "sh", 'ସ' to "s", 'ହ' to "h",
            'ୟ' to "y", 'ୱ' to "w", 'ଡ଼' to "r", 'ଢ଼' to "rh"
        ),
        nuktaConsonants = mapOf(
            'ଡ' to "r", 'ଢ' to "rh", 'ଯ' to "y"
        ),
        specials = mapOf('ଽ' to "'"),
        digits = digitMap(0x0B66)
    )

    private fun bengaliSpec(isAssamese: Boolean): ScriptSpec = ScriptSpec(
        inherentVowel = if (isAssamese) "o" else "a",
        deleteFinalSchwa = true,
        keepClusterFinalSchwa = true,
        viramaChar = '্',
        nuktaChar = '়',
        anusvaraChar = 'ং',
        chandrabinduChar = 'ঁ',
        visargaChar = 'ঃ',
        vowels = mapOf(
            'অ' to if (isAssamese) "o" else "a",
            'আ' to "a", 'ই' to "i", 'ঈ' to "ee",
            'উ' to "u", 'ঊ' to "oo", 'ঋ' to "ri",
            'এ' to "e", 'ঐ' to "oi", 'ও' to "o", 'ঔ' to "ou"
        ),
        matras = mapOf(
            'া' to "a", 'ি' to "i", 'ী' to "i",
            'ু' to "u", 'ূ' to "u", 'ৃ' to "ri",
            'ে' to "e", 'ৈ' to "oi", 'ো' to "o", 'ৌ' to "ou"
        ),
        consonants = mapOf(
            'ক' to "k", 'খ' to "kh", 'গ' to "g", 'ঘ' to "gh", 'ঙ' to "ng",
            'চ' to "ch", 'ছ' to "chh", 'জ' to "j", 'ঝ' to "jh", 'ঞ' to "ny",
            'ট' to "t", 'ঠ' to "th", 'ড' to "d", 'ঢ' to "dh", 'ণ' to "n",
            'ত' to "t", 'থ' to "th", 'দ' to "d", 'ধ' to "dh", 'ন' to "n",
            'প' to "p", 'ফ' to "ph", 'ব' to "b", 'ভ' to "bh", 'ম' to "m",
            'য' to "j", 'র' to "r", 'ৰ' to "r", 'ল' to "l", 'ৱ' to "w",
            'শ' to if (isAssamese) "x" else "sh",
            'ষ' to if (isAssamese) "x" else "sh",
            'স' to if (isAssamese) "x" else "s",
            'হ' to "h", 'য়' to "y", 'ড়' to "r", 'ঢ়' to "rh", 'ৎ' to "t"
        ),
        nuktaConsonants = mapOf(
            'ড' to "r", 'ঢ' to "rh", 'য' to "y"
        ),
        specials = mapOf('ৎ' to "t", 'ঽ' to "'"),
        digits = digitMap(0x09E6)
    )

    private val gujaratiSpec = ScriptSpec(
        inherentVowel = "a",
        deleteFinalSchwa = true,
        keepClusterFinalSchwa = true,
        viramaChar = '્',
        nuktaChar = '઼',
        anusvaraChar = 'ં',
        chandrabinduChar = 'ઁ',
        visargaChar = 'ઃ',
        vowels = mapOf(
            'અ' to "a", 'આ' to "aa", 'ઇ' to "i", 'ઈ' to "ee",
            'ઉ' to "u", 'ઊ' to "oo", 'ઋ' to "ru",
            'એ' to "e", 'ઐ' to "ai", 'ઓ' to "o", 'ઔ' to "au",
            'ઑ' to "o", 'ઍ' to "e"
        ),
        matras = mapOf(
            'ા' to "a", 'િ' to "i", 'ી' to "i",
            'ુ' to "u", 'ૂ' to "u", 'ૃ' to "ru",
            'ે' to "e", 'ૈ' to "ai", 'ો' to "o", 'ૌ' to "au",
            'ૉ' to "o", 'ૅ' to "e"
        ),
        consonants = mapOf(
            'ક' to "k", 'ખ' to "kh", 'ગ' to "g", 'ઘ' to "gh", 'ઙ' to "ng",
            'ચ' to "ch", 'છ' to "chh", 'જ' to "j", 'ઝ' to "jh", 'ઞ' to "ny",
            'ટ' to "t", 'ઠ' to "th", 'ડ' to "d", 'ઢ' to "dh", 'ણ' to "n",
            'ત' to "t", 'થ' to "th", 'દ' to "d", 'ધ' to "dh", 'ન' to "n",
            'પ' to "p", 'ફ' to "f", 'બ' to "b", 'ભ' to "bh", 'મ' to "m",
            'ય' to "y", 'ર' to "r", 'લ' to "l", 'ળ' to "l", 'વ' to "v",
            'શ' to "sh", 'ષ' to "sh", 'સ' to "s", 'હ' to "h"
        ),
        specials = mapOf('ૐ' to "Om", 'ઽ' to "'"),
        digits = digitMap(0x0AE6)
    )

    private val gurmukhiSpec = ScriptSpec(
        inherentVowel = "a",
        deleteFinalSchwa = true,
        keepClusterFinalSchwa = false,
        viramaChar = '੍',
        nuktaChar = '਼',
        anusvaraChar = 'ਂ',
        chandrabinduChar = 'ਁ',
        visargaChar = 'ਃ',
        vowels = mapOf(
            'ਅ' to "a", 'ਆ' to "aa", 'ਇ' to "i", 'ਈ' to "ee",
            'ਉ' to "u", 'ਊ' to "oo", 'ਏ' to "e", 'ਐ' to "ai",
            'ਓ' to "o", 'ਔ' to "au"
        ),
        matras = mapOf(
            'ਾ' to "a", 'ਿ' to "i", 'ੀ' to "i",
            'ੁ' to "u", 'ੂ' to "u", 'ੇ' to "e", 'ੈ' to "ai",
            'ੋ' to "o", 'ੌ' to "au"
        ),
        consonants = mapOf(
            'ਕ' to "k", 'ਖ' to "kh", 'ਗ' to "g", 'ਘ' to "gh", 'ਙ' to "ng",
            'ਚ' to "ch", 'ਛ' to "chh", 'ਜ' to "j", 'ਝ' to "jh", 'ਞ' to "ny",
            'ਟ' to "t", 'ਠ' to "th", 'ਡ' to "d", 'ਢ' to "dh", 'ਣ' to "n",
            'ਤ' to "t", 'ਥ' to "th", 'ਦ' to "d", 'ਧ' to "dh", 'ਨ' to "n",
            'ਪ' to "p", 'ਫ' to "ph", 'ਬ' to "b", 'ਭ' to "bh", 'ਮ' to "m",
            'ਯ' to "y", 'ਰ' to "r", 'ਲ' to "l", 'ਲ਼' to "l", 'ਵ' to "v",
            'ਸ਼' to "sh", 'ਸ' to "s", 'ਹ' to "h",
            'ਖ਼' to "kh", 'ਗ਼' to "gh", 'ਜ਼' to "z", 'ਫ਼' to "f", 'ੜ' to "r"
        ),
        nuktaConsonants = mapOf(
            'ਸ' to "sh", 'ਖ' to "kh", 'ਗ' to "gh", 'ਜ' to "z", 'ਫ' to "f", 'ਲ' to "l"
        ),
        specials = mapOf('ੴ' to "Ik Onkar"),
        digits = digitMap(0x0A66)
    )

    private val tamilSpec = ScriptSpec(
        inherentVowel = "a",
        deleteFinalSchwa = false,
        keepClusterFinalSchwa = true,
        viramaChar = '்',
        nuktaChar = '\uFFFF',
        anusvaraChar = 'ஂ',
        chandrabinduChar = '\uFFFF',
        visargaChar = 'ஃ',
        vowels = mapOf(
            'அ' to "a", 'ஆ' to "aa", 'இ' to "i", 'ஈ' to "ee",
            'உ' to "u", 'ஊ' to "oo", 'எ' to "e", 'ஏ' to "e",
            'ஐ' to "ai", 'ஒ' to "o", 'ஓ' to "o", 'ஔ' to "au"
        ),
        matras = mapOf(
            'ா' to "a", 'ி' to "i", 'ீ' to "ee",
            'ு' to "u", 'ூ' to "oo", 'ெ' to "e", 'ே' to "e",
            'ை' to "ai", 'ொ' to "o", 'ோ' to "o", 'ௌ' to "au"
        ),
        consonants = mapOf(
            'க' to "k", 'ங' to "ng", 'ச' to "ch", 'ஞ' to "ny",
            'ட' to "t", 'ண' to "n", 'த' to "th", 'ந' to "n",
            'ப' to "p", 'ம' to "m", 'ய' to "y", 'ர' to "r",
            'ல' to "l", 'வ' to "v", 'ழ' to "zh", 'ள' to "l",
            'ற' to "r", 'ன' to "n", 'ஜ' to "j", 'ஷ' to "sh",
            'ஸ' to "s", 'ஹ' to "h"
        ),
        specials = mapOf('ௐ' to "Om"),
        digits = digitMap(0x0BE6)
    )

    private val teluguSpec = ScriptSpec(
        inherentVowel = "a",
        deleteFinalSchwa = false,
        keepClusterFinalSchwa = true,
        viramaChar = '్',
        nuktaChar = '\uFFFF',
        anusvaraChar = 'ం',
        chandrabinduChar = 'ఁ',
        visargaChar = 'ః',
        vowels = mapOf(
            'అ' to "a", 'ఆ' to "aa", 'ఇ' to "i", 'ఈ' to "ee",
            'ఉ' to "u", 'ఊ' to "oo", 'ఋ' to "ru", 'ఎ' to "e",
            'ఏ' to "e", 'ఐ' to "ai", 'ఒ' to "o", 'ఓ' to "o", 'ఔ' to "au"
        ),
        matras = mapOf(
            'ా' to "a", 'ి' to "i", 'ీ' to "ee",
            'ు' to "u", 'ూ' to "oo", 'ృ' to "ru",
            'ె' to "e", 'ే' to "e", 'ై' to "ai",
            'ొ' to "o", 'ో' to "o", 'ౌ' to "au"
        ),
        consonants = mapOf(
            'క' to "k", 'ఖ' to "kh", 'గ' to "g", 'ఘ' to "gh", 'ఙ' to "ng",
            'చ' to "ch", 'ఛ' to "chh", 'జ' to "j", 'ఝ' to "jh", 'ఞ' to "ny",
            'ట' to "t", 'ఠ' to "th", 'డ' to "d", 'ఢ' to "dh", 'ణ' to "n",
            'త' to "t", 'థ' to "th", 'ద' to "d", 'ధ' to "dh", 'న' to "n",
            'ప' to "p", 'ఫ' to "ph", 'బ' to "b", 'భ' to "bh", 'మ' to "m",
            'య' to "y", 'ర' to "r", 'ఱ' to "r", 'ల' to "l", 'ళ' to "l",
            'వ' to "v", 'శ' to "sh", 'ష' to "sh", 'స' to "s", 'హ' to "h"
        ),
        digits = digitMap(0x0C66)
    )

    private val kannadaSpec = ScriptSpec(
        inherentVowel = "a",
        deleteFinalSchwa = false,
        keepClusterFinalSchwa = true,
        viramaChar = '್',
        nuktaChar = '಼',
        anusvaraChar = 'ಂ',
        chandrabinduChar = 'ಁ',
        visargaChar = 'ಃ',
        vowels = mapOf(
            'ಅ' to "a", 'ಆ' to "aa", 'ಇ' to "i", 'ಈ' to "ee",
            'ಉ' to "u", 'ಊ' to "oo", 'ಋ' to "ru", 'ಎ' to "e",
            'ಏ' to "e", 'ಐ' to "ai", 'ಒ' to "o", 'ಓ' to "o", 'ಔ' to "au"
        ),
        matras = mapOf(
            'ಾ' to "a", 'ಿ' to "i", 'ೀ' to "ee",
            'ು' to "u", 'ೂ' to "oo", 'ೃ' to "ru",
            'ೆ' to "e", 'ೇ' to "e", 'ೈ' to "ai",
            'ೊ' to "o", 'ೋ' to "o", 'ೌ' to "au"
        ),
        consonants = mapOf(
            'ಕ' to "k", 'ಖ' to "kh", 'ಗ' to "g", 'ಘ' to "gh", 'ಙ' to "ng",
            'ಚ' to "ch", 'ಛ' to "chh", 'ಜ' to "j", 'ಝ' to "jh", 'ಞ' to "ny",
            'ಟ' to "t", 'ಠ' to "th", 'ಡ' to "d", 'ಢ' to "dh", 'ಣ' to "n",
            'ತ' to "t", 'ಥ' to "th", 'ದ' to "d", 'ಧ' to "dh", 'ನ' to "n",
            'ಪ' to "p", 'ಫ' to "ph", 'ಬ' to "b", 'ಭ' to "bh", 'ಮ' to "m",
            'ಯ' to "y", 'ರ' to "r", 'ಱ' to "r", 'ಲ' to "l", 'ಳ' to "l",
            'ವ' to "v", 'ಶ' to "sh", 'ಷ' to "sh", 'ಸ' to "s", 'ಹ' to "h"
        ),
        digits = digitMap(0x0CE6)
    )

    private val malayalamSpec = ScriptSpec(
        inherentVowel = "a",
        deleteFinalSchwa = false,
        keepClusterFinalSchwa = true,
        viramaChar = '്',
        nuktaChar = '\uFFFF',
        anusvaraChar = 'ം',
        chandrabinduChar = 'ഁ',
        visargaChar = 'ഃ',
        vowels = mapOf(
            'അ' to "a", 'ആ' to "aa", 'ഇ' to "i", 'ഈ' to "ee",
            'ഉ' to "u", 'ഊ' to "oo", 'ഋ' to "ru", 'എ' to "e",
            'ഏ' to "e", 'ഐ' to "ai", 'ഒ' to "o", 'ഓ' to "o", 'ഔ' to "au"
        ),
        matras = mapOf(
            'ാ' to "a", 'ി' to "i", 'ീ' to "ee",
            'ു' to "u", 'ൂ' to "oo", 'ൃ' to "ru",
            'െ' to "e", 'േ' to "e", 'ൈ' to "ai",
            'ൊ' to "o", 'ോ' to "o", 'ൌ' to "au", 'ൗ' to "au"
        ),
        consonants = mapOf(
            'ക' to "k", 'ഖ' to "kh", 'ഗ' to "g", 'ഘ' to "gh", 'ങ' to "ng",
            'ച' to "ch", 'ഛ' to "chh", 'ജ' to "j", 'ഝ' to "jh", 'ഞ' to "ny",
            'ട' to "t", 'ഠ' to "th", 'ഡ' to "d", 'ഢ' to "dh", 'ണ' to "n",
            'ത' to "t", 'ഥ' to "th", 'ദ' to "d", 'ധ' to "dh", 'ന' to "n",
            'പ' to "p", 'ഫ' to "ph", 'ബ' to "b", 'ഭ' to "bh", 'മ' to "m",
            'യ' to "y", 'ര' to "r", 'റ' to "r", 'ല' to "l", 'ള' to "l",
            'ഴ' to "zh", 'വ' to "v", 'ശ' to "sh", 'ഷ' to "sh", 'സ' to "s", 'ഹ' to "h"
        ),
        specials = mapOf(
            // Malayalam chillu letters
            'ൺ' to "n", 'ൻ' to "n", 'ർ' to "r", 'ൽ' to "l", 'ൾ' to "l", 'ൿ' to "k"
        ),
        digits = digitMap(0x0D66)
    )
}
