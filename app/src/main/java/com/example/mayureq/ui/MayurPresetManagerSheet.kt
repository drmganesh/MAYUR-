package com.example.mayureq.ui
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mayureq.MayurEqController
import com.example.mayureq.data.DuplicateImportPolicy
import com.example.mayureq.data.MayurPresetCodec
import com.example.mayureq.data.MayurPresetIoHelper
import com.example.mayureq.data.PresetExportFormat
import com.example.mayureq.data.PresetImportSummary
import com.example.mayureq.model.MayurEqMode
import com.example.mayureq.model.MayurEqPreset
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import kotlinx.coroutines.launch
import ui.theme.EditorialColors

private enum class PresetSortOrder(val label: String) {
    NAME("Name"),
    NEWEST("Newest"),
    SOURCE("Source")
}

@Composable
internal fun MayurPresetManagerSheet(
    controller: MayurEqController,
    builtIns: List<MayurEqPreset>,
    customs: List<MayurEqPreset>,
    activePresetName: String,
    colors: EditorialColors,
    onApply: (MayurEqPreset) -> Unit,
    onRequestSaveNew: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var sortOrder by remember { mutableStateOf(PresetSortOrder.NAME) }
    var duplicatePolicy by remember { mutableStateOf(DuplicateImportPolicy.RENAME_COPY) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    var isImporting by remember { mutableStateOf(false) }
    var importDone by remember { mutableIntStateOf(0) }
    var importTotal by remember { mutableIntStateOf(0) }
    var importCurrentFile by remember { mutableStateOf("") }
    var importSummary by remember { mutableStateOf<PresetImportSummary?>(null) }

    var exportTargets by remember { mutableStateOf<List<MayurEqPreset>?>(null) }
    var pendingSaveFormat by remember { mutableStateOf(PresetExportFormat.MAYUR_JSON) }
    var pendingSavePresets by remember { mutableStateOf<List<MayurEqPreset>>(emptyList()) }
    var statusNotice by remember { mutableStateOf<Pair<String, List<String>>?>(null) }

    var renamingPreset by remember { mutableStateOf<MayurEqPreset?>(null) }
    var deletingPresets by remember { mutableStateOf<List<MayurEqPreset>?>(null) }
    var viewingWarningsPreset by remember { mutableStateOf<MayurEqPreset?>(null) }

    val multiImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            isImporting = true
            importDone = 0
            importTotal = uris.size
            val (parsed, count) = MayurPresetIoHelper.readPresetUris(context, uris) { done, total, name ->
                importDone = done
                importTotal = total
                importCurrentFile = name
            }
            val summary = controller.importParsedPresets(parsed, count, duplicatePolicy)
            isImporting = false
            importSummary = summary
        }
    }

    val folderImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isImporting = true
            importCurrentFile = "Scanning folder…"
            val uris = MayurPresetIoHelper.collectFolderPresetUris(context, treeUri)
            if (uris.isEmpty()) {
                isImporting = false
                importSummary = PresetImportSummary(
                    totalFilesScanned = 0,
                    importedCount = 0,
                    renamedCount = 0,
                    replacedCount = 0,
                    skippedDuplicatesCount = 0,
                    failedCount = 0,
                    warnings = listOf("No .json, .txt, or .zip preset files found in the selected folder."),
                    failures = emptyList()
                )
                return@launch
            }
            importTotal = uris.size
            val (parsed, count) = MayurPresetIoHelper.readPresetUris(context, uris) { done, total, name ->
                importDone = done
                importTotal = total
                importCurrentFile = name
            }
            val summary = controller.importParsedPresets(parsed, count, duplicatePolicy)
            isImporting = false
            importSummary = summary
        }
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { destUri ->
        if (destUri == null || pendingSavePresets.isEmpty()) return@rememberLauncherForActivityResult
        val targets = pendingSavePresets
        val format = pendingSaveFormat
        scope.launch {
            val result = MayurPresetIoHelper.writeExportToUri(context, destUri, targets, format)
            result.onSuccess { res ->
                statusNotice = "Exported ${res.exportedCount} preset(s)" to res.warnings
            }.onFailure { err ->
                statusNotice = "Export failed" to listOf(err.message ?: "Unable to write file.")
            }
        }
    }

    val allPresets = remember(builtIns, customs) { builtIns + customs }
    val filteredPresets = remember(allPresets, searchQuery, sortOrder) {
        val q = searchQuery.trim().lowercase()
        val matched = if (q.isEmpty()) {
            allPresets
        } else {
            allPresets.filter {
                it.name.lowercase().contains(q) || it.source.label.lowercase().contains(q)
            }
        }
        when (sortOrder) {
            PresetSortOrder.NAME -> matched.sortedWith(compareBy<MayurEqPreset> { it.isBuiltIn.not() }.thenBy { it.name.lowercase() })
            PresetSortOrder.NEWEST -> matched.sortedWith(compareByDescending<MayurEqPreset> { it.updatedAtMs }.thenBy { it.name.lowercase() })
            PresetSortOrder.SOURCE -> matched.sortedWith(compareBy<MayurEqPreset> { it.source.label }.thenBy { it.name.lowercase() })
        }
    }

    val selectableIds = remember(customs) { customs.map { it.id }.toSet() }
    val effectiveSelectedIds = remember(selectedIds, selectableIds) { selectedIds.intersect(selectableIds) }
    val selectedPresets = remember(customs, effectiveSelectedIds) {
        customs.filter { it.id in effectiveSelectedIds }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.86f)
            .padding(horizontal = 16.dp)
            .testTag("mayur_preset_manager_sheet"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Preset Manager",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 19.sp,
                    color = colors.textPrimary
                )
                Text(
                    text = "${customs.size} saved • ${builtIns.size} built-in",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 12.sp,
                    color = colors.textSecondary
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("mayur_preset_manager_close")
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Close Preset Manager", tint = colors.textSecondary)
            }
        }

        // Action Bar: Import Multiple, Folder, Export All, Save Current
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { multiImportLauncher.launch(arrayOf("application/json", "text/plain", "application/zip", "*/*")) },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.testTag("mayur_preset_import_btn")
            ) {
                Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Import Multiple", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
            }
            OutlinedButton(
                onClick = { folderImportLauncher.launch(null) },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.testTag("mayur_preset_import_folder_btn")
            ) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Folder", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
            }
            OutlinedButton(
                onClick = { exportTargets = if (selectedPresets.isNotEmpty()) selectedPresets else allPresets },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.testTag("mayur_preset_export_btn")
            ) {
                Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (selectedPresets.isNotEmpty()) "Export (${selectedPresets.size})" else "Export All",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp
                )
            }
            OutlinedButton(
                onClick = onRequestSaveNew,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.testTag("mayur_preset_save_new_btn")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Save Current", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
            }
        }

        // Duplicate Import Policy + Live Import Progress
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Duplicates:",
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.5.sp,
                color = colors.textSecondary,
                modifier = Modifier.padding(end = 2.dp)
            )
            DuplicateImportPolicy.entries.forEach { policy ->
                FilterChip(
                    selected = duplicatePolicy == policy,
                    onClick = { duplicatePolicy = policy },
                    label = { Text(policy.label, fontSize = 11.sp, fontFamily = PlusJakartaFontFamily) }
                )
            }
        }

        if (isImporting) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.surfaceTinted,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (importTotal > 0) "Importing $importDone / $importTotal: $importCurrentFile" else importCurrentFile,
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (importTotal > 0) {
                        LinearProgressIndicator(
                            progress = { (importDone.toFloat() / importTotal.coerceAtLeast(1)).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        // Search + Sort
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search presets or source…", fontFamily = PlusJakartaFontFamily, fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(19.dp)) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("mayur_preset_search_input")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PresetSortOrder.entries.forEach { order ->
                    FilterChip(
                        selected = sortOrder == order,
                        onClick = { sortOrder = order },
                        label = { Text(order.label, fontSize = 11.5.sp, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold) }
                    )
                }
            }
            if (effectiveSelectedIds.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = { deletingPresets = selectedPresets },
                        modifier = Modifier.testTag("mayur_preset_delete_selected_btn")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Delete (${selectedPresets.size})", fontSize = 11.5.sp)
                    }
                    TextButton(onClick = { selectedIds = emptySet() }) {
                        Text("Clear", fontSize = 11.5.sp)
                    }
                }
            } else if (customs.isNotEmpty()) {
                TextButton(onClick = { selectedIds = selectableIds }) {
                    Text("Select All", fontSize = 11.5.sp)
                }
            }
        }

        // Preset List
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("mayur_preset_list"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            if (filteredPresets.isEmpty()) {
                item(key = "empty") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surfaceTinted,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No matching presets found. Import Poweramp .json, Equalizer APO .txt, or .zip files above.",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 13.sp,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            } else {
                items(filteredPresets, key = { it.id }) { preset ->
                    val isSelected = preset.id in effectiveSelectedIds
                    PresetManagerRow(
                        preset = preset,
                        isActive = preset.name == activePresetName,
                        isChecked = isSelected,
                        canSelect = !preset.isBuiltIn,
                        colors = colors,
                        onCheckedChange = { checked ->
                            selectedIds = if (checked) selectedIds + preset.id else selectedIds - preset.id
                        },
                        onApply = { onApply(preset) },
                        onRename = { renamingPreset = preset },
                        onDuplicate = { controller.duplicatePreset(preset) },
                        onExportSingle = { exportTargets = listOf(preset) },
                        onShareSingle = {
                            scope.launch {
                                val res = MayurPresetIoHelper.createShareIntent(context, listOf(preset), PresetExportFormat.MAYUR_JSON)
                                res.onSuccess { (intent, _) ->
                                    runCatching { context.startActivity(intent) }.onFailure { err ->
                                        statusNotice = "Share failed" to listOf(err.message ?: "No compatible app found to share this file.")
                                    }
                                }.onFailure { err ->
                                    statusNotice = "Share failed" to listOf(err.message ?: "Unable to share preset.")
                                }
                            }
                        },
                        onDelete = { deletingPresets = listOf(preset) },
                        onShowWarnings = { viewingWarningsPreset = preset }
                    )
                }
            }
        }
    }

    // Export Format & Destination Dialog
    exportTargets?.let { targets ->
        ExportPresetsDialog(
            presets = targets,
            colors = colors,
            onDismiss = { exportTargets = null },
            onSaveToDevice = { format ->
                exportTargets = null
                pendingSaveFormat = format
                pendingSavePresets = targets
                val stem = if (targets.size == 1) targets[0].name else "mayur_eq_presets_${targets.size}"
                val suggested = MayurPresetCodec.sanitizeFileName(stem, format.extension)
                createDocumentLauncher.launch(suggested)
            },
            onShare = { format ->
                exportTargets = null
                scope.launch {
                    val res = MayurPresetIoHelper.createShareIntent(context, targets, format)
                    res.onSuccess { (intent, exportInfo) ->
                        if (exportInfo.warnings.isNotEmpty()) {
                            statusNotice = "Sharing ${exportInfo.exportedCount} preset(s)" to exportInfo.warnings
                        }
                        runCatching { context.startActivity(intent) }.onFailure { err ->
                            statusNotice = "Share failed" to listOf(err.message ?: "No compatible app found to share this file.")
                        }
                    }.onFailure { err ->
                        statusNotice = "Share failed" to listOf(err.message ?: "Unable to prepare share file.")
                    }
                }
            }
        )
    }

    // Rename Dialog
    renamingPreset?.let { target ->
        var text by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renamingPreset = null },
            title = { Text("Rename Preset", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(MayurPresetCodec.MAX_PRESET_NAME_LENGTH) },
                    label = { Text("Preset name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        controller.renamePreset(target.id, text)
                        renamingPreset = null
                    },
                    enabled = text.trim().isNotEmpty()
                ) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renamingPreset = null }) { Text("Cancel") } }
        )
    }

    // Delete Confirmation Dialog
    deletingPresets?.let { targets ->
        AlertDialog(
            onDismissRequest = { deletingPresets = null },
            title = {
                Text(
                    if (targets.size == 1) "Delete Preset?" else "Delete ${targets.size} Presets?",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    if (targets.size == 1) "Delete '${targets[0].name}'? Other presets will not be affected."
                    else "Remove the ${targets.size} selected presets from MAYUR?",
                    fontFamily = PlusJakartaFontFamily
                )
            },
            confirmButton = {
                Button(onClick = {
                    controller.deletePresets(targets.map { it.id }.toSet())
                    selectedIds = selectedIds - targets.map { it.id }.toSet()
                    deletingPresets = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deletingPresets = null }) { Text("Cancel") } }
        )
    }

    // Import Result Summary Dialog
    importSummary?.let { summary ->
        ImportSummaryDialog(summary = summary, onDismiss = { importSummary = null })
    }

    // Warnings Detail Dialog
    viewingWarningsPreset?.let { target ->
        AlertDialog(
            onDismissRequest = { viewingWarningsPreset = null },
            title = { Text("Compatibility Notes", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(target.name, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    target.warnings.forEach { w ->
                        Text("• $w", fontFamily = PlusJakartaFontFamily, fontSize = 12.5.sp)
                    }
                }
            },
            confirmButton = { Button(onClick = { viewingWarningsPreset = null }) { Text("OK") } }
        )
    }

    // Export / Share Status Dialog
    statusNotice?.let { (title, notes) ->
        AlertDialog(
            onDismissRequest = { statusNotice = null },
            title = { Text(title, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (notes.isEmpty()) {
                        Text("Completed cleanly with no warnings.", fontFamily = PlusJakartaFontFamily, fontSize = 13.sp)
                    } else {
                        notes.forEach { n ->
                            Text("• $n", fontFamily = PlusJakartaFontFamily, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = { Button(onClick = { statusNotice = null }) { Text("Done") } }
        )
    }
}

@Composable
private fun PresetManagerRow(
    preset: MayurEqPreset,
    isActive: Boolean,
    isChecked: Boolean,
    canSelect: Boolean,
    colors: EditorialColors,
    onCheckedChange: (Boolean) -> Unit,
    onApply: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onExportSingle: () -> Unit,
    onShareSingle: () -> Unit,
    onDelete: () -> Unit,
    onShowWarnings: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val modeDesc = if (preset.config.mode == MayurEqMode.GRAPHIC) {
        "Graphic • ${preset.config.graphic.bandCount}b"
    } else {
        "Parametric • ${preset.config.parametricBands.size}b"
    }

    Surface(
        onClick = onApply,
        shape = RoundedCornerShape(16.dp),
        color = if (isActive) colors.accentPill else colors.surface,
        border = BorderStroke(1.dp, if (isActive) colors.accentStrong.copy(alpha = 0.55f) else colors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("mayur_preset_row_${preset.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .padding(start = if (canSelect) 4.dp else 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (canSelect) {
                Checkbox(
                    checked = isChecked,
                    onCheckedChange = onCheckedChange,
                    modifier = Modifier.testTag("mayur_preset_check_${preset.id}")
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = preset.name,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = if (isActive) colors.onAccentPill else colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isActive) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = "Active preset",
                            tint = colors.onAccentPill,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                Text(
                    text = "${preset.source.label} • $modeDesc",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 11.sp,
                    color = if (isActive) colors.onAccentPill.copy(alpha = 0.85f) else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (preset.warnings.isNotEmpty()) {
                IconButton(onClick = onShowWarnings) {
                    Icon(
                        Icons.Rounded.WarningAmber,
                        contentDescription = "View compatibility warnings",
                        tint = if (isActive) colors.onAccentPill else colors.accentStrong,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = "Preset actions for ${preset.name}",
                        tint = if (isActive) colors.onAccentPill else colors.textSecondary
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Apply") },
                        leadingIcon = { Icon(Icons.Rounded.CheckCircle, contentDescription = null) },
                        onClick = { menuExpanded = false; onApply() }
                    )
                    if (!preset.isBuiltIn) {
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                            onClick = { menuExpanded = false; onRename() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Duplicate") },
                        leadingIcon = { Icon(Icons.Rounded.FileCopy, contentDescription = null) },
                        onClick = { menuExpanded = false; onDuplicate() }
                    )
                    DropdownMenuItem(
                        text = { Text("Export") },
                        leadingIcon = { Icon(Icons.Rounded.FileUpload, contentDescription = null) },
                        onClick = { menuExpanded = false; onExportSingle() }
                    )
                    DropdownMenuItem(
                        text = { Text("Share") },
                        leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                        onClick = { menuExpanded = false; onShareSingle() }
                    )
                    if (!preset.isBuiltIn) {
                        DropdownMenuItem(
                            text = { Text("Delete") },
                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                            onClick = { menuExpanded = false; onDelete() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportPresetsDialog(
    presets: List<MayurEqPreset>,
    colors: EditorialColors,
    onDismiss: () -> Unit,
    onSaveToDevice: (PresetExportFormat) -> Unit,
    onShare: (PresetExportFormat) -> Unit
) {
    var selectedFormat by remember { mutableStateOf(if (presets.size > 1) PresetExportFormat.ZIP_MAYUR else PresetExportFormat.MAYUR_JSON) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (presets.size == 1) "Export '${presets[0].name}'" else "Export ${presets.size} Presets",
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PresetExportFormat.entries.forEach { fmt ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { selectedFormat = fmt },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedFormat == fmt,
                            onClick = { selectedFormat = fmt }
                        )
                        Text(
                            text = fmt.label,
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 13.sp,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (selectedFormat == PresetExportFormat.POWERAMP_JSON || selectedFormat == PresetExportFormat.ZIP_POWERAMP) {
                    Text(
                        text = "Note: MAYUR-only settings (Tone, Compressor, Limiter, Balance, Auto-Headroom) cannot be stored in Poweramp format.",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.5.sp,
                        color = colors.textSecondary
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSaveToDevice(selectedFormat) }) {
                Text("Save File")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onShare(selectedFormat) }) { Text("Share") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
private fun ImportSummaryDialog(
    summary: PresetImportSummary,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import Summary", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Files scanned: ${summary.totalFilesScanned}", fontFamily = PlusJakartaFontFamily, fontSize = 13.sp)
                Text("Imported successfully: ${summary.importedCount}", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                if (summary.renamedCount > 0) Text("Renamed duplicates: ${summary.renamedCount}", fontFamily = PlusJakartaFontFamily, fontSize = 12.5.sp)
                if (summary.replacedCount > 0) Text("Replaced existing: ${summary.replacedCount}", fontFamily = PlusJakartaFontFamily, fontSize = 12.5.sp)
                if (summary.skippedDuplicatesCount > 0) Text("Skipped duplicates: ${summary.skippedDuplicatesCount}", fontFamily = PlusJakartaFontFamily, fontSize = 12.5.sp)
                if (summary.failedCount > 0) Text("Failed: ${summary.failedCount}", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)

                if (summary.warnings.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Compatibility Warnings", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                    summary.warnings.take(15).forEach { w ->
                        Text("• $w", fontFamily = PlusJakartaFontFamily, fontSize = 11.5.sp)
                    }
                }
                if (summary.failures.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Failed Files", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                    summary.failures.take(15).forEach { f ->
                        Text("• ${f.sourceName}: ${f.reason}", fontFamily = PlusJakartaFontFamily, fontSize = 11.5.sp)
                    }
                }
            }
        },
        confirmButton = { Button(onClick = onDismiss) { Text("Done") } }
    )
}
