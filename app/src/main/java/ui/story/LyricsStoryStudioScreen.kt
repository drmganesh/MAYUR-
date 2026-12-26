package ui.story

import android.content.ContentUris
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.model.Song
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import data.story.StoryExportEngine
import data.story.StoryMediaCapabilities
import data.story.StoryMediaStoreRepository
import data.story.StoryVideoExporter
import domain.lyrics.LyricsAppearanceConfig
import domain.lyrics.LyricsDocument
import domain.lyrics.LyricsTimingState
import domain.story.StoryBackgroundMode
import domain.story.StoryEncoderCapabilities
import domain.story.StoryExportState
import domain.story.StoryProject
import domain.story.StoryVisualPreset
import domain.story.formatStoryClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ui.theme.EditorialColors
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Full-screen optional **Lyrics Story Studio** experience.
 *
 * Allows users to compose, customize, preview, trim (up to 60s), export locally via MediaCodec/EGL,
 * and share animated word-synchronized lyric videos via Android's native Sharesheet.
 *
 * Strictly user-initiated: never starts exports automatically or runs in the background without action.
 */
@Composable
fun LyricsStoryStudioScreen(
    song: Song?,
    document: LyricsDocument?,
    appearance: LyricsAppearanceConfig,
    timingState: LyricsTimingState,
    currentPositionMs: Long,
    accentColor: Color,
    colors: EditorialColors,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    exportEngineOverride: StoryExportEngine? = null,
    mediaStoreRepoOverride: StoryMediaStoreRepository? = null,
    capabilitiesOverride: StoryEncoderCapabilities? = null,
    enablePreviewLoop: Boolean = true
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember(context, mediaStoreRepoOverride) {
        mediaStoreRepoOverride ?: StoryMediaStoreRepository(context)
    }
    val exporter = remember(context, repo, exportEngineOverride) {
        exportEngineOverride ?: StoryVideoExporter(context, repo)
    }
    val capabilities = remember(context, capabilitiesOverride) {
        capabilitiesOverride ?: StoryMediaCapabilities.probe(context)
    }
    val audioAvailability = remember(context, song?.id, song?.dataPath, song?.isOnline, song?.contentUrl) {
        StoryMediaCapabilities.checkAudioAvailability(context, song)
    }

    var project by remember(song?.id) {
        mutableStateOf(
            StoryProject.fromAppearance(
                songId = song?.id ?: 0L,
                songTitle = song?.title ?: "Untitled Track",
                songArtist = song?.artist ?: "Unknown Artist",
                songAlbum = song?.album ?: "",
                trackDurationMs = (song?.durationMs ?: 30_000L).coerceAtLeast(1_000L),
                currentPositionMs = currentPositionMs,
                audioAvailability = audioAvailability,
                appearance = appearance,
                userOffsetMs = timingState.effectiveOffsetMs,
                embeddedOffsetMs = document?.embeddedOffsetMs ?: 0L
            ).copy(resolution = capabilities.recommendedResolution)
        )
    }

    var activeTab by remember { mutableStateOf(StoryStudioTab.FORMAT) }
    var isPreviewPlaying by remember { mutableStateOf(enablePreviewLoop) }
    var previewClipTimeMs by remember { mutableLongStateOf(0L) }
    var showExportSheet by remember { mutableStateOf(false) }
    var exportState by remember { mutableStateOf<StoryExportState>(StoryExportState.Idle) }
    var savedPresets by remember { mutableStateOf(repo.loadCustomPresets()) }
    var activeExportJob by remember { mutableStateOf<Job?>(null) }
    val cancelFlag = remember { AtomicBoolean(false) }

    val clippedLines = remember(
        document?.lines,
        project.trimRange,
        project.userOffsetMs,
        project.embeddedOffsetMs
    ) {
        project.trimRange.shiftLinesToClip(
            originalLines = document?.lines.orEmpty(),
            userOffsetMs = project.userOffsetMs,
            embeddedOffsetMs = project.embeddedOffsetMs
        )
    }

    // Android zero-permission Photo Picker for custom backgrounds
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            project = project.copy(
                background = project.background.copy(
                    mode = StoryBackgroundMode.CUSTOM_IMAGE,
                    customImageUriString = uri.toString()
                )
            )
        }
    }

    // Advance local preview playhead smoothly within [0, trimRange.durationMs]
    LaunchedEffect(enablePreviewLoop, isPreviewPlaying, project.trimRange.durationMs) {
        if (!enablePreviewLoop || !isPreviewPlaying) return@LaunchedEffect
        val maxDur = project.trimRange.durationMs.coerceAtLeast(1_000L)
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                if (lastNanos != 0L) {
                    val dtMs = ((nanos - lastNanos) / 1_000_000L).coerceIn(0L, 100L)
                    previewClipTimeMs = (previewClipTimeMs + dtMs) % maxDur
                }
                lastNanos = nanos
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            cancelFlag.set(true)
            activeExportJob?.cancel()
        }
    }

    BackHandler(enabled = !showExportSheet) { onBack() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.backgroundBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("lyrics_story_studio_screen")
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("story_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to lyrics",
                    tint = colors.textPrimary
                )
            }
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Lyrics Story Studio",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${project.aspectRatio.label} • ${project.resolution.displayName} • ${capabilities.resolveOutputFps(project.resolution, project.prefer60Fps)} FPS",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 11.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("story_header_summary")
                )
            }
            Button(
                onClick = {
                    if (exportState is StoryExportState.Success || exportState is StoryExportState.Cancelled || exportState is StoryExportState.Error) {
                        exportState = StoryExportState.Idle
                    }
                    showExportSheet = true
                },
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("story_open_export_button")
            ) {
                Icon(Icons.Rounded.MovieCreation, contentDescription = null, tint = Color(0xFF101014), modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Export", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF101014), maxLines = 1)
            }
        }

        // Live WYSIWYG Preview Stage
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.46f)
                .padding(horizontal = 20.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            LyricsStoryPreviewCanvas(
                project = project,
                song = song,
                clippedLines = clippedLines,
                clipTimeMs = previewClipTimeMs,
                albumGlowColor = accentColor,
                onLyricsOffsetChange = { nx, ny ->
                    project = project.copy(
                        typography = project.typography.copy(posXFraction = nx, posYFraction = ny).clamped()
                    )
                }
            )
        }

        // Preview Scrubbing Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { isPreviewPlaying = !isPreviewPlaying },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("story_preview_play_toggle")
            ) {
                Icon(
                    imageVector = if (isPreviewPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPreviewPlaying) "Pause preview" else "Play preview",
                    tint = accentColor
                )
            }
            Text(
                text = formatStoryClock(previewClipTimeMs),
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.sp,
                color = colors.textSecondary
            )
            Slider(
                value = previewClipTimeMs.toFloat().coerceIn(0f, project.trimRange.durationMs.coerceAtLeast(1_000L).toFloat()),
                valueRange = 0f..project.trimRange.durationMs.coerceAtLeast(1_000L).toFloat(),
                onValueChange = { previewClipTimeMs = it.toLong() },
                colors = SliderDefaults.colors(
                    thumbColor = accentColor,
                    activeTrackColor = accentColor,
                    inactiveTrackColor = colors.cardBorder
                ),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp)
                    .testTag("story_preview_scrubber")
            )
            Text(
                text = formatStoryClock(project.trimRange.durationMs),
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.sp,
                color = colors.textSecondary
            )
        }

        // Tab Bar (pinned above scrollable controls)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StoryStudioTab.entries.forEach { tab ->
                val selected = activeTab == tab
                Surface(
                    onClick = { activeTab = tab },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) accentColor.copy(alpha = 0.2f) else colors.surfaceElevated,
                    border = BorderStroke(1.dp, if (selected) accentColor else colors.cardBorder),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("story_tab_${tab.name.lowercase()}")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = tab.label,
                            fontFamily = OutfitFontFamily,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = if (selected) accentColor else colors.textPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Active Editor Panel
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.54f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            when (activeTab) {
                StoryStudioTab.FORMAT -> StoryFormatControls(
                    project = project,
                    capabilities = capabilities,
                    accentColor = accentColor,
                    colors = colors,
                    onUpdateProject = { fn -> project = fn(project) },
                    onSeekPreview = { previewClipTimeMs = it }
                )
                StoryStudioTab.BACKGROUND -> StoryBackgroundControls(
                    project = project,
                    capabilities = capabilities,
                    accentColor = accentColor,
                    colors = colors,
                    onPickCustomImage = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onUpdateProject = { fn -> project = fn(project) }
                )
                StoryStudioTab.ANIMATION -> StoryAnimationControls(
                    project = project,
                    accentColor = accentColor,
                    colors = colors,
                    onUpdateProject = { fn -> project = fn(project) }
                )
                StoryStudioTab.STYLE -> StoryStyleControls(
                    project = project,
                    savedPresets = savedPresets,
                    accentColor = accentColor,
                    colors = colors,
                    onUpdateProject = { fn -> project = fn(project) },
                    onSavePreset = { name ->
                        val p = StoryVisualPreset(
                            id = UUID.randomUUID().toString(),
                            name = name,
                            aspectRatio = project.aspectRatio,
                            backgroundMode = if (project.background.mode == StoryBackgroundMode.TRANSPARENT) StoryBackgroundMode.ALBUM_ART else project.background.mode,
                            animationStyle = project.animationStyle,
                            fontPair = project.typography.fontPair,
                            activeWordColorArgb = project.typography.activeWordColorArgb,
                            completedWordColorArgb = project.typography.completedWordColorArgb,
                            upcomingWordColorArgb = project.typography.upcomingWordColorArgb,
                            gradientMode = project.typography.gradientMode,
                            shadowEnabled = project.typography.shadowEnabled,
                            glowEnabled = project.typography.glowEnabled,
                            textAlignment = project.typography.textAlignment,
                            blurIntensity = project.background.blurIntensity,
                            darkOverlayOpacity = project.background.darkOverlayOpacity
                        )
                        savedPresets = repo.saveCustomPreset(p)
                    },
                    onApplyPreset = { preset ->
                        project = project.copy(
                            aspectRatio = preset.aspectRatio,
                            animationStyle = preset.animationStyle,
                            background = project.background.copy(
                                mode = preset.backgroundMode,
                                blurIntensity = preset.blurIntensity,
                                darkOverlayOpacity = preset.darkOverlayOpacity
                            ),
                            typography = project.typography.copy(
                                fontPair = preset.fontPair,
                                activeWordColorArgb = preset.activeWordColorArgb,
                                completedWordColorArgb = preset.completedWordColorArgb,
                                upcomingWordColorArgb = preset.upcomingWordColorArgb,
                                gradientMode = preset.gradientMode,
                                shadowEnabled = preset.shadowEnabled,
                                glowEnabled = preset.glowEnabled,
                                textAlignment = preset.textAlignment
                            )
                        )
                    },
                    onDeletePreset = { id -> savedPresets = repo.deleteCustomPreset(id) }
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showExportSheet) {
        LyricsStoryExportSheet(
            project = project,
            capabilities = capabilities,
            exportState = exportState,
            accentColor = accentColor,
            colors = colors,
            onStartExport = {
                if (activeExportJob?.isActive == true) return@LyricsStoryExportSheet
                cancelFlag.set(false)
                exportState = StoryExportState.Preparing
                activeExportJob = scope.launch {
                    val artworkBitmap = withContext(Dispatchers.IO) {
                        loadSongArtworkBitmap(context, song)
                    }
                    try {
                        exporter.export(
                            project = project,
                            song = song,
                            originalLines = document?.lines.orEmpty(),
                            albumArtworkBitmap = artworkBitmap,
                            capabilities = capabilities,
                            isCancelled = cancelFlag,
                            onState = { st -> exportState = st }
                        )
                    } finally {
                        if (artworkBitmap != null && !artworkBitmap.isRecycled) {
                            artworkBitmap.recycle()
                        }
                    }
                }
            },
            onCancelExport = {
                cancelFlag.set(true)
                activeExportJob?.cancel()
                exportState = StoryExportState.Cancelled
            },
            onShareVideo = { uriString, mimeType ->
                val shareIntent = repo.buildShareIntent(Uri.parse(uriString), mimeType)
                runCatching { context.startActivity(shareIntent) }
            },
            onDismiss = { showExportSheet = false }
        )
    }
}

private suspend fun loadSongArtworkBitmap(context: android.content.Context, song: Song?): Bitmap? {
    if (song == null) return null
    val artUri = song.artworkUrl?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
        ?: if (!song.isOnline && song.albumId > 0L) {
            ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), song.albumId)
        } else null

    if (artUri != null) {
        val loaded = runCatching {
            val req = ImageRequest.Builder(context)
                .data(artUri)
                .allowHardware(false)
                .size(1080)
                .build()
            val result = context.imageLoader.execute(req)
            if (result is SuccessResult) {
                val drawable = result.drawable
                if (drawable is android.graphics.drawable.BitmapDrawable) {
                    drawable.bitmap?.copy(Bitmap.Config.ARGB_8888, false)
                } else null
            } else null
        }.getOrNull()
        if (loaded != null) return loaded
    }

    return runCatching {
        if (artUri != null) {
            decodeSampledBitmapFromUri(context, artUri, maxDimension = 1080)
        } else null
    }.getOrNull()
}

private fun decodeSampledBitmapFromUri(
    context: android.content.Context,
    uri: Uri,
    maxDimension: Int
): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, bounds)
    } ?: return null

    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > maxDimension) {
        sampleSize *= 2
    }

    val decodeOptions = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, decodeOptions)
    }
}
