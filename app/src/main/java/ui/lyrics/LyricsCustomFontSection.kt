package ui.lyrics

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import data.lyrics.LyricsCustomFontManager
import data.lyrics.StagedFontPreview
import domain.lyrics.ImportedLyricsFont
import domain.lyrics.LyricsVisualConfig
import domain.lyrics.LyricsWordCapitalization
import domain.lyrics.applyWordCapitalization
import kotlinx.coroutines.launch
import ui.theme.EditorialColors

private val SUPPORTED_FONT_MIME_TYPES = arrayOf(
    "font/ttf",
    "font/otf",
    "application/x-font-ttf",
    "application/x-font-opentype",
    "application/octet-stream"
)

private const val CAPITALIZATION_PREVIEW_PHRASE = "I love music every day"

/**
 * Custom Lyrics Fonts importer/manager (.ttf / .otf) stored strictly offline in app-private storage.
 * Provides system file picker import, preview-before-apply dialog, replace, delete, and default restore.
 */
@Composable
fun LyricsCustomFontsSection(
    visual: LyricsVisualConfig,
    accentColor: Color,
    colors: EditorialColors,
    onUpdateVisual: ((LyricsVisualConfig) -> LyricsVisualConfig) -> Unit
) {
    val context = LocalContext.current
    val manager = remember(context) { LyricsCustomFontManager.getInstance(context) }
    val importedFonts by manager.fontsFlow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var pendingPreview by remember { mutableStateOf<StagedFontPreview?>(null) }
    var replaceTargetId by remember { mutableStateOf<String?>(null) }
    var deleteCandidate by remember { mutableStateOf<ImportedLyricsFont?>(null) }
    var isImporting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            pendingPreview?.let { manager.discardStagedPreview(it) }
        }
    }

    val fontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) {
            // User cancelled file picker; restore cleanly with no error.
            replaceTargetId = null
            return@rememberLauncherForActivityResult
        }
        isImporting = true
        errorMessage = null
        val targetId = replaceTargetId
        scope.launch {
            val result = manager.stagePreviewFromUri(uri, replaceFontId = targetId)
            isImporting = false
            result.onSuccess { staged ->
                pendingPreview?.let { manager.discardStagedPreview(it) }
                pendingPreview = staged
            }.onFailure { err ->
                replaceTargetId = null
                errorMessage = err.message ?: "Could not import this font file."
            }
        }
    }

    val activeCustomFont = remember(visual.customFontId, importedFonts) {
        visual.customFontId?.let { id -> importedFonts.firstOrNull { it.id == id } }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lyrics_custom_fonts_section"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "CUSTOM FONTS (.TTF / .OTF)",
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                letterSpacing = 1.1.sp,
                color = accentColor
            )
            Text(
                text = "Offline · private",
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.sp,
                color = colors.textMuted
            )
        }

        // Action row: Import Font + Default Typography restore
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = {
                    replaceTargetId = null
                    errorMessage = null
                    fontPickerLauncher.launch(SUPPORTED_FONT_MIME_TYPES)
                },
                enabled = !isImporting,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor,
                    contentColor = Color(0xFF101014)
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("lyrics_import_font_button")
            ) {
                if (isImporting) {
                    CircularProgressIndicator(
                        color = Color(0xFF101014),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.FileOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isImporting) "Validating…" else "Import Font",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    maxLines = 1
                )
            }

            OutlinedButton(
                onClick = { onUpdateVisual { it.copy(customFontId = null) } },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    width = if (activeCustomFont == null) 1.5.dp else 1.dp,
                    color = if (activeCustomFont == null) accentColor else colors.cardBorder
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("lyrics_default_font_button")
            ) {
                if (activeCustomFont == null) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Text(
                    text = "Default",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    color = if (activeCustomFont == null) accentColor else colors.textPrimary,
                    maxLines = 1
                )
            }
        }

        // Validation / Import error feedback
        if (!errorMessage.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF3A1D24),
                border = BorderStroke(1.dp, Color(0xFFFF6B81).copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("lyrics_import_font_error")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = Color(0xFFFF8A9B),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = errorMessage.orEmpty(),
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.5.sp,
                        color = Color(0xFFFFD6DC),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { errorMessage = null }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss error",
                            tint = Color(0xFFFFD6DC),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Imported fonts list (or concise empty-state hint)
        if (importedFonts.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.surfaceElevated,
                border = BorderStroke(1.dp, colors.cardBorder.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FontDownload,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "No custom fonts yet. Import a .ttf or .otf file to preview and apply it to synced lyrics.",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.5.sp,
                        color = colors.textSecondary
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                importedFonts.forEach { font ->
                    val isSelected = activeCustomFont?.id == font.id
                    val fontFamily = remember(font.id, font.sha256, font.importedAtMs) {
                        manager.getComposeFontFamily(font.id) ?: FontFamily.Default
                    }
                    Surface(
                        onClick = { onUpdateVisual { it.copy(customFontId = font.id) } },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) accentColor.copy(alpha = 0.16f) else colors.surfaceElevated,
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) accentColor else colors.cardBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .testTag("lyrics_custom_font_item_${font.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = font.familyName,
                                        fontFamily = fontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = if (isSelected) accentColor else colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Selected",
                                            tint = accentColor,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "${font.format} · ${font.formattedSize} · ${if (isSelected) "Active" else "Tap to apply"}",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 11.sp,
                                    color = if (isSelected) accentColor.copy(alpha = 0.9f) else colors.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            IconButton(
                                onClick = {
                                    replaceTargetId = font.id
                                    errorMessage = null
                                    fontPickerLauncher.launch(SUPPORTED_FONT_MIME_TYPES)
                                },
                                modifier = Modifier.testTag("lyrics_replace_font_${font.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SwapHoriz,
                                    contentDescription = "Replace ${font.familyName}",
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            IconButton(
                                onClick = { deleteCandidate = font },
                                modifier = Modifier.testTag("lyrics_delete_font_${font.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete ${font.familyName}",
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Preview-before-apply dialog
    pendingPreview?.let { preview ->
        val isReplacing = replaceTargetId != null
        val duplicate = preview.duplicateOf
        AlertDialog(
            onDismissRequest = {
                manager.discardStagedPreview(preview)
                pendingPreview = null
                replaceTargetId = null
            },
            containerColor = colors.surface,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            title = {
                Text(
                    text = if (isReplacing) "Replace Custom Font" else "Preview Font",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = preview.familyName,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = accentColor
                        )
                        Text(
                            text = "${preview.fileName} · ${preview.format} · ${
                                if (preview.sizeBytes >= 1024L * 1024L) {
                                    String.format(java.util.Locale.US, "%.1f MB", preview.sizeBytes / (1024f * 1024f))
                                } else {
                                    "${(preview.sizeBytes / 1024L).coerceAtLeast(1L)} KB"
                                }
                            }",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 11.5.sp,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (duplicate != null && !isReplacing) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = accentColor.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = "Already imported as \"${duplicate.familyName}\". Applying will select the existing copy.",
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 11.5.sp,
                                color = colors.textPrimary,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.surfaceElevated,
                        border = BorderStroke(1.dp, colors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("lyrics_font_preview_dialog_sample")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = applyWordCapitalization(CAPITALIZATION_PREVIEW_PHRASE, visual.wordCapitalization),
                                fontFamily = preview.previewFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                color = colors.textPrimary
                            )
                            Text(
                                text = applyWordCapitalization("Don't stop — feel the rhythm!", visual.wordCapitalization),
                                fontFamily = preview.previewFontFamily,
                                fontSize = 14.sp,
                                color = colors.textSecondary
                            )
                            Text(
                                text = "0123456789 · Aa Bb Cc · स्वर",
                                fontFamily = preview.previewFontFamily,
                                fontSize = 12.5.sp,
                                color = colors.textMuted
                            )
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        manager.discardStagedPreview(preview)
                        pendingPreview = null
                        replaceTargetId = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", fontFamily = PlusJakartaFontFamily, color = colors.textSecondary)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val targetId = replaceTargetId
                        scope.launch {
                            val committed = manager.commitStagedPreview(preview, replaceFontId = targetId)
                            pendingPreview = null
                            replaceTargetId = null
                            committed.onSuccess { record ->
                                onUpdateVisual { it.copy(customFontId = record.id) }
                            }.onFailure { err ->
                                errorMessage = err.message ?: "Failed saving custom font."
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = Color(0xFF101014)
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("lyrics_font_preview_apply_button")
                ) {
                    Text(
                        text = when {
                            isReplacing -> "Replace & Apply"
                            duplicate != null -> "Select Existing"
                            else -> "Import & Apply"
                        },
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        )
    }

    // Delete confirmation dialog
    deleteCandidate?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            containerColor = colors.surface,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            title = {
                Text(
                    text = "Remove Custom Font?",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Delete \"${target.familyName}\" from MAYUR? If it is currently active, lyrics will safely switch back to your default font.",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 13.sp
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { deleteCandidate = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", fontFamily = PlusJakartaFontFamily, color = colors.textSecondary)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val removeId = target.id
                        deleteCandidate = null
                        scope.launch {
                            manager.deleteFont(removeId)
                            if (visual.customFontId == removeId) {
                                onUpdateVisual { it.copy(customFontId = null) }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFE05263),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("lyrics_confirm_delete_font_button")
                ) {
                    Text("Delete", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

/**
 * Word-by-Word Lyrics capitalization style selector with instant live preview.
 */
@Composable
fun LyricsWordCapitalizationSection(
    visual: LyricsVisualConfig,
    accentColor: Color,
    colors: EditorialColors,
    onUpdateVisual: ((LyricsVisualConfig) -> LyricsVisualConfig) -> Unit
) {
    val activeCustomFont = rememberCustomLyricsFontFamily(visual.customFontId)
    val previewPair = remember(visual.fontPair, visual.useFontPair) {
        if (visual.useFontPair) visual.fontPair.resolve() else null
    }
    val previewFamily = activeCustomFont ?: previewPair?.activeFamily ?: OutfitFontFamily
    val livePreviewText = remember(visual.wordCapitalization) {
        applyWordCapitalization(CAPITALIZATION_PREVIEW_PHRASE, visual.wordCapitalization)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lyrics_word_capitalization_section"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "WORD CAPITALIZATION",
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                letterSpacing = 1.1.sp,
                color = accentColor
            )
            Text(
                text = visual.wordCapitalization.displayName,
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                color = colors.textMuted
            )
        }

        // Live preview banner
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = colors.surfaceElevated,
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "LIVE PREVIEW",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.5.sp,
                    letterSpacing = 1.0.sp,
                    color = accentColor
                )
                Text(
                    text = livePreviewText,
                    fontFamily = previewFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("lyrics_capitalization_live_preview")
                )
            }
        }

        val options = LyricsWordCapitalization.entries
        for (rowStart in options.indices step 2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (i in rowStart until minOf(rowStart + 2, options.size)) {
                    val mode = options[i]
                    val selected = visual.wordCapitalization == mode
                    Surface(
                        onClick = { onUpdateVisual { it.copy(wordCapitalization = mode) } },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) accentColor.copy(alpha = 0.18f) else colors.surfaceElevated,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) accentColor else colors.cardBorder
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .testTag("lyrics_cap_${mode.name.lowercase()}")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = mode.displayName,
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                    color = if (selected) accentColor else colors.textPrimary,
                                    maxLines = 1
                                )
                                Text(
                                    text = mode.subtitle,
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 10.sp,
                                    color = colors.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
