package com.example.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Official Material Design 3 Shape Scale for MAYUR.
 *
 * Maps directly onto Material 3's 5 standard shape tokens:
 * - extraSmall: 4.dp (badges, progress tracks, small indicators)
 * - small: 8.dp (chips, snackbars, compact tags)
 * - medium: 12.dp (cards, inputs, menus, tonal buttons)
 * - large: 16.dp (featured cards, floating banners, panels)
 * - extraLarge: 28.dp (bottom sheets top corners, dialogs, search bars, FAB containers)
 */
val SonoraShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

/**
 * Semantic Material 3 shape aliases for specialized MAYUR surfaces.
 * Avoids ad-hoc corner radii scattered across Composables.
 */
object MayurShapeTokens {
    val Full: Shape = CircleShape
    val Badge: Shape = RoundedCornerShape(4.dp)
    val Chip: Shape = RoundedCornerShape(8.dp)
    val Snackbar: Shape = RoundedCornerShape(12.dp)
    val Card: Shape = RoundedCornerShape(16.dp)
    val ElevatedCard: Shape = RoundedCornerShape(20.dp)
    val Dialog: Shape = RoundedCornerShape(28.dp)
    val SearchField: Shape = CircleShape
    val SheetTop: Shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val FloatingNavBar: Shape = RoundedCornerShape(32.dp)
    val FloatingNavIndicator: Shape = CircleShape
    val Button: Shape = CircleShape
    val TextField: Shape = RoundedCornerShape(12.dp)
}
