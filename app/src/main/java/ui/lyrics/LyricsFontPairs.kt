package ui.lyrics

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.lyrics.LyricsFontBase
import domain.lyrics.LyricsFontPairId

/**
 * Resolves each of the 32 [LyricsFontPairId] entries to genuine bundled/system Compose [FontFamily]
 * instances with full native Android Unicode fallback for Devanagari, Odia, and other scripts.
 */
internal fun LyricsFontBase.toComposeFontFamily(): FontFamily = when (this) {
    LyricsFontBase.OUTFIT -> OutfitFontFamily
    LyricsFontBase.PLUS_JAKARTA -> PlusJakartaFontFamily
    LyricsFontBase.SANS_SERIF -> FontFamily.SansSerif
    LyricsFontBase.SERIF -> FontFamily.Serif
    LyricsFontBase.MONOSPACE -> FontFamily.Monospace
    LyricsFontBase.CURSIVE -> FontFamily.Cursive
}

internal fun Int.toComposeWeight(): FontWeight = when {
    this >= 800 -> FontWeight.ExtraBold
    this >= 700 -> FontWeight.Bold
    this >= 600 -> FontWeight.SemiBold
    this >= 500 -> FontWeight.Medium
    else -> FontWeight.Normal
}

/**
 * Resolved typography palette for a single lyric line derived from a [LyricsFontPairId].
 */
data class ResolvedLyricsFontPair(
    val activeFamily: FontFamily,
    val completedFamily: FontFamily,
    val upcomingFamily: FontFamily,
    val supportingFamily: FontFamily,
    val activeWeight: FontWeight,
    val inactiveWeight: FontWeight,
    val activeLetterSpacingSp: Float,
    val inactiveLetterSpacingSp: Float,
    val italicActiveDefault: Boolean,
    val italicSupportingDefault: Boolean
)

fun LyricsFontPairId.resolve(): ResolvedLyricsFontPair = ResolvedLyricsFontPair(
    activeFamily = activeBase.toComposeFontFamily(),
    completedFamily = completedBase.toComposeFontFamily(),
    upcomingFamily = upcomingBase.toComposeFontFamily(),
    supportingFamily = supportingBase.toComposeFontFamily(),
    activeWeight = activeWeightValue.toComposeWeight(),
    inactiveWeight = inactiveWeightValue.toComposeWeight(),
    activeLetterSpacingSp = activeLetterSpacingSp,
    inactiveLetterSpacingSp = inactiveLetterSpacingSp,
    italicActiveDefault = italicActiveDefault,
    italicSupportingDefault = italicSupportingDefault
)
