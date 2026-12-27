package domain.lyrics

import java.util.Locale

/**
 * Display-time word capitalization styles for synchronized and word-by-word lyrics.
 * Original lyric text and timestamps are never mutated; transformation applies strictly at render time.
 */
enum class LyricsWordCapitalization(
    val displayName: String,
    val subtitle: String,
    val exampleText: String
) {
    ORIGINAL(
        displayName = "Original",
        subtitle = "Preserve source lyric casing",
        exampleText = "I love music every day"
    ),
    UPPERCASE(
        displayName = "UPPERCASE",
        subtitle = "Block letters",
        exampleText = "I LOVE MUSIC EVERY DAY"
    ),
    TITLE_CASE(
        displayName = "Title Case",
        subtitle = "Capitalize every word",
        exampleText = "I Love Music Every Day"
    ),
    LOWERCASE(
        displayName = "lowercase",
        subtitle = "Small letters",
        exampleText = "i love music every day"
    )
}

/**
 * Applies a display-time [LyricsWordCapitalization] transform without altering punctuation,
 * spacing, Indic/non-Latin scripts, or internal apostrophes (e.g. "don't" -> "Don't").
 *
 * When rendering multi-syllable word chunks separately, pass [capitalizeFirstLetter] = false
 * for continuation syllables so "beau" + "tiful" renders as "Beautiful" instead of "BeauTiful".
 */
fun applyWordCapitalization(
    text: String,
    mode: LyricsWordCapitalization,
    capitalizeFirstLetter: Boolean = true,
    locale: Locale = Locale.getDefault()
): String {
    if (text.isEmpty() || mode == LyricsWordCapitalization.ORIGINAL) return text
    return when (mode) {
        LyricsWordCapitalization.ORIGINAL -> text
        LyricsWordCapitalization.UPPERCASE -> text.uppercase(locale)
        LyricsWordCapitalization.LOWERCASE -> text.lowercase(locale)
        LyricsWordCapitalization.TITLE_CASE -> toSmartTitleCase(text, capitalizeFirstLetter, locale)
    }
}

private fun toSmartTitleCase(
    text: String,
    capitalizeFirstLetter: Boolean,
    locale: Locale
): String {
    val lowered = text.lowercase(locale)
    val sb = StringBuilder(lowered.length)
    var startOfWord = capitalizeFirstLetter
    var i = 0
    while (i < lowered.length) {
        val cp = lowered.codePointAt(i)
        val charCount = Character.charCount(cp)
        val isLetter = Character.isLetter(cp)
        val isDigit = Character.isDigit(cp)
        when {
            isLetter -> {
                if (startOfWord) {
                    val chunk = lowered.substring(i, i + charCount)
                    val title = if (charCount == 1) {
                        val upper = chunk.uppercase(locale)
                        upper
                    } else {
                        String(Character.toChars(Character.toTitleCase(cp)))
                    }
                    sb.append(title)
                    startOfWord = false
                } else {
                    sb.appendCodePoint(cp)
                }
            }
            isDigit -> {
                sb.appendCodePoint(cp)
                startOfWord = false
            }
            cp == '\''.code || cp == '’'.code -> {
                // Keep internal contractions natural ("don't" -> "Don't").
                sb.appendCodePoint(cp)
                val nextIdx = i + charCount
                val hasLetterBefore = i > 0 && Character.isLetter(lowered.codePointBefore(i))
                val hasLetterAfter = nextIdx < lowered.length && Character.isLetter(lowered.codePointAt(nextIdx))
                startOfWord = !(hasLetterBefore && hasLetterAfter)
            }
            Character.isWhitespace(cp) ||
                cp == '-'.code || cp == '–'.code || cp == '—'.code ||
                cp == '/'.code || cp == '('.code || cp == '['.code ||
                cp == '{'.code || cp == '"'.code || cp == '“'.code ||
                cp == '‘'.code -> {
                sb.appendCodePoint(cp)
                startOfWord = true
            }
            else -> {
                sb.appendCodePoint(cp)
            }
        }
        i += charCount
    }
    return sb.toString()
}

/**
 * Metadata for a validated user-imported custom lyrics font stored in app-private storage.
 */
data class ImportedLyricsFont(
    val id: String,
    val familyName: String,
    val fileName: String,
    val format: String,
    val sizeBytes: Long,
    val sha256: String,
    val importedAtMs: Long
) {
    val fileExtension: String
        get() = if (format.equals("OTF", ignoreCase = true)) "otf" else "ttf"

    val formattedSize: String
        get() = when {
            sizeBytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", sizeBytes / (1024f * 1024f))
            sizeBytes >= 1024L -> "${sizeBytes / 1024L} KB"
            else -> "$sizeBytes B"
        }
}
