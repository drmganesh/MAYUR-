package ui.achievements

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Checkroom
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.CompassCalibration
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Weekend
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.PlusJakartaFontFamily
import domain.achievements.AchievementCategory
import domain.achievements.BadgeShape
import domain.achievements.BadgeWithStatus
import domain.achievements.PetCosmeticDefinition
import domain.achievements.PetCosmeticSlot
import domain.achievements.ProfileBadgeDefinition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

object AchievementThemeColors {
    val AmoledBg = Color(0xFF05070B)
    val CardSurface = Color(0xFF0D111A)
    val CardSurfaceElevated = Color(0xFF141B29)
    val CardBorder = Color(0xFF222D42)
    val Gold = Color(0xFFFFD54F)
    val GoldDeep = Color(0xFFFFB300)
    val PeacockTeal = Color(0xFF00D4B4)
    val PeacockBlue = Color(0xFF1E88E5)
    val TextPrimary = Color(0xFFF4F7FC)
    val TextSecondary = Color(0xFFA7B4C9)
    val TextMuted = Color(0xFF6B7890)
    val LockedBg = Color(0xFF151922)
    val LockedStroke = Color(0xFF2B3446)
}

fun achievementIconForKey(iconKey: String): ImageVector = when (iconKey) {
    "music_note" -> Icons.Rounded.MusicNote
    "headphones" -> Icons.Rounded.Headphones
    "explore", "compass" -> Icons.Rounded.Explore
    "trophy", "legend" -> Icons.Rounded.EmojiEvents
    "moon", "night" -> Icons.Rounded.Nightlight
    "clock", "schedule" -> Icons.Rounded.Schedule
    "calendar" -> Icons.Rounded.CalendarMonth
    "fire", "streak" -> Icons.Rounded.LocalFireDepartment
    "sparkle", "discovery" -> Icons.Rounded.AutoAwesome
    "artist" -> Icons.Rounded.PersonSearch
    "genre" -> Icons.Rounded.CompassCalibration
    "regional", "globe" -> Icons.Rounded.Public
    "playlist_add" -> Icons.Rounded.PlaylistAdd
    "playlist_stack" -> Icons.Rounded.QueueMusic
    "curator" -> Icons.Rounded.LibraryMusic
    "library" -> Icons.Rounded.CollectionsBookmark
    "album" -> Icons.Rounded.Album
    "sun", "sunrise" -> Icons.Rounded.WbSunny
    "weekend" -> Icons.Rounded.Weekend
    "pet", "paw" -> Icons.Rounded.Pets
    "heart" -> Icons.Rounded.Favorite
    "wardrobe", "style" -> Icons.Rounded.Checkroom
    "crown", "royal" -> Icons.Rounded.WorkspacePremium
    "diamond" -> Icons.Rounded.Diamond
    else -> Icons.Rounded.Star
}

fun categoryIcon(category: AchievementCategory): ImageVector = when (category) {
    AchievementCategory.LISTENING -> Icons.Rounded.Headphones
    AchievementCategory.DISCOVERY -> Icons.Rounded.Explore
    AchievementCategory.PLAYLISTS -> Icons.Rounded.QueueMusic
    AchievementCategory.EXPLORATION -> Icons.Rounded.Public
    AchievementCategory.DAILY -> Icons.Rounded.LocalFireDepartment
    AchievementCategory.PET -> Icons.Rounded.Pets
    AchievementCategory.SPECIAL -> Icons.Rounded.WorkspacePremium
}

fun formatUnlockDate(timestampMs: Long): String {
    if (timestampMs <= 0L) return "Not yet unlocked"
    return SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(timestampMs))
}

/**
 * Custom vector Canvas emblem for MAYUR's 13 profile badges.
 * Locked badges render as a refined slate silhouette; unlocked badges glow with metallic peacock-gold highlights.
 */
@Composable
fun ProfileBadgeEmblem(
    badge: ProfileBadgeDefinition,
    unlocked: Boolean,
    size: Dp = 62.dp,
    modifier: Modifier = Modifier
) {
    val primary = if (unlocked) Color(badge.primaryColorArgb) else Color(0xFF283142)
    val secondary = if (unlocked) Color(badge.secondaryColorArgb) else Color(0xFF171C26)
    val glow = if (unlocked) Color(badge.glowColorArgb) else Color(0xFF3E4B63)

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val cx = w * 0.5f
            val cy = h * 0.5f
            val r = minOf(w, h) * 0.44f

            if (unlocked) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(glow.copy(alpha = 0.34f), Color.Transparent),
                        center = Offset(cx, cy),
                        radius = minOf(w, h) * 0.50f
                    ),
                    radius = minOf(w, h) * 0.50f,
                    center = Offset(cx, cy)
                )
            }

            val fillBrush = Brush.linearGradient(
                colors = listOf(primary, secondary),
                start = Offset(cx - r, cy - r),
                end = Offset(cx + r, cy + r)
            )
            val strokeColor = if (unlocked) glow.copy(alpha = 0.92f) else AchievementThemeColors.LockedStroke
            val strokeWidth = (w * 0.048f).coerceAtLeast(1.8f)

            when (badge.shape) {
                BadgeShape.CIRCLE -> {
                    drawCircle(brush = fillBrush, radius = r, center = Offset(cx, cy))
                    drawCircle(color = strokeColor, radius = r, center = Offset(cx, cy), style = Stroke(strokeWidth))
                    if (unlocked) {
                        drawCircle(
                            color = Color.White.copy(alpha = 0.25f),
                            radius = r * 0.80f,
                            center = Offset(cx, cy),
                            style = Stroke(strokeWidth * 0.45f)
                        )
                    }
                }

                BadgeShape.HEXAGON -> {
                    val path = Path()
                    for (i in 0 until 6) {
                        val rad = Math.toRadians(-90.0 + i * 60.0)
                        val px = cx + cos(rad).toFloat() * r
                        val py = cy + sin(rad).toFloat() * r
                        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    }
                    path.close()
                    drawPath(path, brush = fillBrush)
                    drawPath(path, color = strokeColor, style = Stroke(strokeWidth, join = StrokeJoin.Round))
                }

                BadgeShape.SHIELD -> {
                    val path = Path().apply {
                        moveTo(cx, cy - r)
                        lineTo(cx + r * 0.84f, cy - r * 0.62f)
                        lineTo(cx + r * 0.72f, cy + r * 0.24f)
                        quadraticTo(cx + r * 0.45f, cy + r * 0.78f, cx, cy + r * 1.02f)
                        quadraticTo(cx - r * 0.45f, cy + r * 0.78f, cx - r * 0.72f, cy + r * 0.24f)
                        lineTo(cx - r * 0.84f, cy - r * 0.62f)
                        close()
                    }
                    drawPath(path, brush = fillBrush)
                    drawPath(path, color = strokeColor, style = Stroke(strokeWidth, join = StrokeJoin.Round))
                }

                BadgeShape.CREST -> {
                    val path = Path()
                    val points = 12
                    for (i in 0 until points) {
                        val rad = Math.toRadians(-90.0 + i * (360.0 / points))
                        val radius = if (i % 2 == 0) r * 1.04f else r * 0.84f
                        val px = cx + cos(rad).toFloat() * radius
                        val py = cy + sin(rad).toFloat() * radius
                        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    }
                    path.close()
                    drawPath(path, brush = fillBrush)
                    drawPath(path, color = strokeColor, style = Stroke(strokeWidth, join = StrokeJoin.Round))
                }
            }
        }

        Icon(
            imageVector = if (unlocked) achievementIconForKey(badge.iconKey) else Icons.Rounded.Lock,
            contentDescription = if (unlocked) "${badge.name} badge unlocked" else "${badge.name} badge locked",
            tint = if (unlocked) Color.White else AchievementThemeColors.TextMuted,
            modifier = Modifier.size(size * 0.40f)
        )
    }
}

/**
 * Compact pill showcasing one of the user's selected Featured Profile Badges (max 3).
 */
@Composable
fun FeaturedBadgeChip(
    badgeStatus: BadgeWithStatus,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val glow = Color(badgeStatus.definition.glowColorArgb)
    Surface(
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF101624),
        border = BorderStroke(0.9.dp, glow.copy(alpha = 0.55f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            ProfileBadgeEmblem(
                badge = badgeStatus.definition,
                unlocked = true,
                size = 22.dp
            )
            Text(
                text = badgeStatus.definition.name,
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                color = AchievementThemeColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Custom vector Canvas thumbnail for any 3D wearable Pet Cosmetic (Outfits, Headphones, Sunglasses).
 */
@Composable
fun CosmeticThumbnailCanvas(
    cosmetic: PetCosmeticDefinition,
    unlocked: Boolean,
    size: Dp = 64.dp,
    modifier: Modifier = Modifier
) {
    val primary = if (unlocked) Color(cosmetic.primaryColorArgb) else Color(0xFF2A3242)
    val accent = if (unlocked) Color(cosmetic.accentColorArgb) else Color(0xFF47546B)
    val secondary = if (unlocked) Color(cosmetic.secondaryColorArgb) else Color(0xFF1A202D)

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val strokeW = (w * 0.055f).coerceAtLeast(2f)

        when (cosmetic.slot) {
            PetCosmeticSlot.OUTFIT -> {
                // Stylized jacket/hoodie/kurta torso silhouette with collar & gold trim
                val bodyW = w * 0.54f
                val bodyH = h * 0.58f
                val left = cx - bodyW * 0.5f
                val top = cy - bodyH * 0.44f

                // Sleeves
                drawRoundRect(
                    color = secondary,
                    topLeft = Offset(left - w * 0.14f, top + h * 0.05f),
                    size = Size(w * 0.20f, bodyH * 0.62f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
                )
                drawRoundRect(
                    color = secondary,
                    topLeft = Offset(left + bodyW - w * 0.06f, top + h * 0.05f),
                    size = Size(w * 0.20f, bodyH * 0.62f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
                )
                // Main garment body
                drawRoundRect(
                    brush = Brush.linearGradient(listOf(primary, secondary)),
                    topLeft = Offset(left, top),
                    size = Size(bodyW, bodyH),
                    cornerRadius = CornerRadius(w * 0.14f, w * 0.14f)
                )
                // Collar V-trim
                val collar = Path().apply {
                    moveTo(cx - bodyW * 0.28f, top + h * 0.02f)
                    lineTo(cx, top + bodyH * 0.36f)
                    lineTo(cx + bodyW * 0.28f, top + h * 0.02f)
                }
                drawPath(collar, color = accent, style = Stroke(strokeW * 0.85f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                // Bottom hem accent
                drawLine(
                    color = accent,
                    start = Offset(left + bodyW * 0.14f, top + bodyH - strokeW),
                    end = Offset(left + bodyW * 0.86f, top + bodyH - strokeW),
                    strokeWidth = strokeW * 0.8f,
                    cap = StrokeCap.Round
                )
            }

            PetCosmeticSlot.HEADPHONES -> {
                // Curved 3D-inspired headphone arch + left/right earcups
                val archSize = minOf(w, h) * 0.64f
                drawArc(
                    color = primary,
                    startAngle = 185f,
                    sweepAngle = 170f,
                    useCenter = false,
                    topLeft = Offset(cx - archSize * 0.5f, cy - archSize * 0.44f),
                    size = Size(archSize, archSize),
                    style = Stroke(width = strokeW * 1.3f, cap = StrokeCap.Round)
                )
                drawArc(
                    color = accent,
                    startAngle = 195f,
                    sweepAngle = 150f,
                    useCenter = false,
                    topLeft = Offset(cx - archSize * 0.5f, cy - archSize * 0.44f - strokeW * 0.25f),
                    size = Size(archSize, archSize),
                    style = Stroke(width = strokeW * 0.45f, cap = StrokeCap.Round)
                )
                val cupW = w * 0.20f
                val cupH = h * 0.34f
                val cupTop = cy - h * 0.02f
                drawRoundRect(
                    brush = Brush.linearGradient(listOf(accent, primary)),
                    topLeft = Offset(cx - archSize * 0.5f - cupW * 0.45f, cupTop),
                    size = Size(cupW, cupH),
                    cornerRadius = CornerRadius(cupW * 0.5f, cupW * 0.5f)
                )
                drawRoundRect(
                    brush = Brush.linearGradient(listOf(accent, primary)),
                    topLeft = Offset(cx + archSize * 0.5f - cupW * 0.55f, cupTop),
                    size = Size(cupW, cupH),
                    cornerRadius = CornerRadius(cupW * 0.5f, cupW * 0.5f)
                )
            }

            PetCosmeticSlot.SUNGLASSES -> {
                val lensW = w * 0.32f
                val lensH = h * 0.26f
                val gap = w * 0.08f
                val leftX = cx - gap * 0.5f - lensW
                val rightX = cx + gap * 0.5f
                val topY = cy - lensH * 0.5f
                val corner = CornerRadius(lensH * 0.45f, lensH * 0.45f)

                val lensBrush = Brush.linearGradient(listOf(primary, secondary))
                drawRoundRect(lensBrush, Offset(leftX, topY), Size(lensW, lensH), corner)
                drawRoundRect(lensBrush, Offset(rightX, topY), Size(lensW, lensH), corner)
                drawRoundRect(accent, Offset(leftX, topY), Size(lensW, lensH), corner, style = Stroke(strokeW * 0.85f))
                drawRoundRect(accent, Offset(rightX, topY), Size(lensW, lensH), corner, style = Stroke(strokeW * 0.85f))
                // Nose bridge
                drawLine(
                    color = accent,
                    start = Offset(leftX + lensW, cy - lensH * 0.08f),
                    end = Offset(rightX, cy - lensH * 0.08f),
                    strokeWidth = strokeW * 0.85f,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}
