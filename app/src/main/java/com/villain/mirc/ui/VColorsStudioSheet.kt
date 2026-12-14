package com.villain.mirc.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.villain.mirc.core.formatting.MircFormatter
import com.villain.mirc.core.formatting.MircPalettes
import com.villain.mirc.core.formatting.VColorsConfig
import com.villain.mirc.core.formatting.VColorsEmotionEntry
import com.villain.mirc.core.formatting.VColorsEmotionPack
import com.villain.mirc.core.formatting.VColorsEmotions
import com.villain.mirc.core.formatting.VColorsEngine
import com.villain.mirc.core.formatting.VColorsMode
import com.villain.mirc.core.formatting.VColorsPreset
import com.villain.mirc.core.formatting.VColorsPresetCategory
import com.villain.mirc.core.formatting.VColorsPresets
import com.villain.mirc.core.storage.prefs.UserPreferencesSnapshot
import com.villain.mirc.toVColorsConfig

private val StudioPreviewBg = Color(0xFF0E1116)
private val StudioPreviewFg = Color(0xFFEAEAEA)
private val SampleChannelNicks = mapOf(
    "VillainBot" to "@",
    "DarkOp" to "@",
    "BDUser" to "+",
)

@Immutable
data class VColorsUpdatePayload(
    val enabled: Boolean? = null,
    val mode: String? = null,
    val selectedPresetId: String? = null,
    val fg: Int? = null,
    val bg: Int? = null,
    val clearBg: Boolean = false,
    val bold: Boolean? = null,
    val underline: Boolean? = null,
    val italic: Boolean? = null,
    val textPrefix: String? = null,
    val textSuffix: String? = null,
    val nickWrapEnabled: Boolean? = null,
    val nickIncludeRank: Boolean? = null,
    val nickPrefix: String? = null,
    val nickSuffix: String? = null,
    val emotionsClassicEnabled: Boolean? = null,
    val emotionsBdchatEnabled: Boolean? = null,
    val matrixOled: Boolean? = null,
)

private enum class StudioTab(val label: String) {
    NORMAL("Normal"),
    DESIGNS("Designs"),
    NICK_COLOR("Nick-Color"),
    EMOTIONS("Emotions"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VColorsStudioSheet(
    prefs: UserPreferencesSnapshot,
    onUpdateVColors: (VColorsUpdatePayload) -> Unit,
    onTestInActiveChat: (sampleText: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val config = remember(prefs) { prefs.toVColorsConfig() }
    var selectedTabIndex by remember {
        mutableIntStateOf(
            if (config.mode == VColorsMode.DESIGN) StudioTab.DESIGNS.ordinal else StudioTab.NORMAL.ordinal
        )
    }
    var sampleText by remember { mutableStateOf("ViLLaiN mIRC V-Colors") }
    var lastTestFeedback by remember { mutableStateOf<String?>(null) }

    val activePresetName = remember(config.selectedPresetId) {
        VColorsPresets.byId(config.selectedPresetId)?.displayName ?: config.selectedPresetId
    }
    val modeSummary = remember(config, activePresetName) {
        when (config.mode) {
            VColorsMode.NORMAL -> buildString {
                append("Normal")
                if (config.fg in 0..15) append(" • FG ${config.fg.toString().padStart(2, '0')}")
                config.bg?.let { append(" • BG ${it.toString().padStart(2, '0')}") }
                if (config.bold) append(" • B")
                if (config.underline) append(" • U")
                if (config.italic) append(" • I")
            }
            VColorsMode.DESIGN -> "Design • $activePresetName" +
                if (config.selectedPresetId == "tx_matrix" && config.matrixOledVariant) " (OLED)" else ""
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .navigationBarsPadding(),
        ) {
            // Header with Master Enable Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.Palette,
                    contentDescription = null,
                    tint = if (config.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "V-Colors Studio",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (config.enabled) "Active • $modeSummary" else "Off • $modeSummary",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (config.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Switch(
                    checked = config.enabled,
                    onCheckedChange = { onUpdateVColors(VColorsUpdatePayload(enabled = it)) },
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close V-Colors Studio")
                }
            }

            // Live Preview Card (always visible above tabs)
            VColorsLivePreviewCard(
                config = config,
                sampleText = sampleText,
                onSampleTextChange = {
                    sampleText = it
                    lastTestFeedback = null
                },
                lastTestFeedback = lastTestFeedback,
                onTestInActiveChat = {
                    onTestInActiveChat(sampleText)
                    lastTestFeedback = "Preview echoed locally to active chat"
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )

            // 4 Studio Tabs
            PrimaryTabRow(selectedTabIndex = selectedTabIndex) {
                StudioTab.entries.forEachIndexed { idx, tab ->
                    Tab(
                        selected = selectedTabIndex == idx,
                        onClick = { selectedTabIndex = idx },
                        text = {
                            Text(
                                text = tab.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        },
                    )
                }
            }

            // Tab Content
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when (StudioTab.entries[selectedTabIndex]) {
                    StudioTab.NORMAL -> NormalColorTab(
                        config = config,
                        onUpdate = onUpdateVColors,
                    )
                    StudioTab.DESIGNS -> DesignsAndEffectsTab(
                        config = config,
                        sampleText = sampleText.ifBlank { "ViLLaiN mIRC" },
                        onUpdate = onUpdateVColors,
                    )
                    StudioTab.NICK_COLOR -> NickColorTab(
                        config = config,
                        onUpdate = onUpdateVColors,
                    )
                    StudioTab.EMOTIONS -> EmotionsTab(
                        config = config,
                        onUpdate = onUpdateVColors,
                        onTryTrigger = { trigger ->
                            sampleText = trigger
                            lastTestFeedback = null
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun VColorsLivePreviewCard(
    config: VColorsConfig,
    sampleText: String,
    onSampleTextChange: (String) -> Unit,
    lastTestFeedback: String?,
    onTestInActiveChat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val effectiveSample = sampleText.ifBlank { "ViLLaiN mIRC V-Colors" }
    val previewRaw = remember(effectiveSample, config) {
        VColorsEngine.formatPreview(
            sampleText = effectiveSample,
            config = config,
            bufferName = "#preview",
            channelNicks = SampleChannelNicks,
        )
    }
    val previewFormatted = remember(previewRaw) {
        MircFormatter.format(previewRaw, defaultFg = StudioPreviewFg, defaultBg = StudioPreviewBg)
    }
    val byteCount = remember(previewRaw) { previewRaw.toByteArray(Charsets.UTF_8).size }
    val nearLimit = byteCount > VColorsEngine.MAX_SAFE_IRC_BYTES

    Surface(
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 2.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "LIVE PREVIEW",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "$byteCount/${VColorsEngine.MAX_SAFE_IRC_BYTES} B",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = if (nearLimit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Dark chat simulation box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioPreviewBg)
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text(
                    text = previewFormatted,
                    color = StudioPreviewFg,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = sampleText,
                    onValueChange = onSampleTextChange,
                    placeholder = { Text("Sample text...") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    onClick = onTestInActiveChat,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Test in Active Chat", style = MaterialTheme.typography.labelMedium)
                }
            }

            if (lastTestFeedback != null) {
                Text(
                    text = lastTestFeedback,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun NormalColorTab(
    config: VColorsConfig,
    onUpdate: (VColorsUpdatePayload) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (config.mode != VColorsMode.NORMAL) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Currently using Designs mode",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    OutlinedButton(
                        onClick = { onUpdate(VColorsUpdatePayload(mode = VColorsMode.NORMAL.name)) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text("Use Normal", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        // Foreground 00-15 + Default 99
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Foreground Color (Ctrl+K)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            FilterChip(
                selected = config.fg == 99,
                onClick = {
                    onUpdate(VColorsUpdatePayload(mode = VColorsMode.NORMAL.name, fg = 99))
                },
                label = { Text("Default (99)", style = MaterialTheme.typography.labelSmall) },
            )
        }
        MircColorSwatchGrid(
            selectedCode = config.fg.takeIf { it in 0..15 },
            onSelect = { code ->
                onUpdate(VColorsUpdatePayload(mode = VColorsMode.NORMAL.name, fg = code))
            },
        )

        // Background 00-15 + Clear BG
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Background Color",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            FilterChip(
                selected = config.bg == null,
                onClick = {
                    onUpdate(VColorsUpdatePayload(mode = VColorsMode.NORMAL.name, clearBg = true))
                },
                label = { Text("Clear BG", style = MaterialTheme.typography.labelSmall) },
            )
        }
        MircColorSwatchGrid(
            selectedCode = config.bg?.takeIf { it in 0..15 },
            onSelect = { code ->
                onUpdate(VColorsUpdatePayload(mode = VColorsMode.NORMAL.name, bg = code))
            },
        )

        // Style Toggles
        Text(
            text = "Text Attributes",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = config.bold,
                onClick = {
                    onUpdate(VColorsUpdatePayload(mode = VColorsMode.NORMAL.name, bold = !config.bold))
                },
                label = { Text("Bold", fontWeight = FontWeight.Bold) },
                modifier = Modifier.weight(1f),
            )
            FilterChip(
                selected = config.underline,
                onClick = {
                    onUpdate(VColorsUpdatePayload(mode = VColorsMode.NORMAL.name, underline = !config.underline))
                },
                label = { Text("Underline") },
                modifier = Modifier.weight(1f),
            )
            FilterChip(
                selected = config.italic,
                onClick = {
                    onUpdate(VColorsUpdatePayload(mode = VColorsMode.NORMAL.name, italic = !config.italic))
                },
                label = { Text("Italic") },
                modifier = Modifier.weight(1f),
            )
        }

        // Prefix & Suffix (preserves mIRC control bytes via ^K / ^B / ^U tokens)
        Text(
            text = "Custom Text Wrapper",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = VColorsEngine.encodeEditableMirc(config.textPrefix),
                onValueChange = {
                    onUpdate(
                        VColorsUpdatePayload(
                            mode = VColorsMode.NORMAL.name,
                            textPrefix = VColorsEngine.decodeEditableMirc(it),
                        )
                    )
                },
                label = { Text("Prefix") },
                placeholder = { Text("e.g. ^K04\u00BB ") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = VColorsEngine.encodeEditableMirc(config.textSuffix),
                onValueChange = {
                    onUpdate(
                        VColorsUpdatePayload(
                            mode = VColorsMode.NORMAL.name,
                            textSuffix = VColorsEngine.decodeEditableMirc(it),
                        )
                    )
                },
                label = { Text("Suffix") },
                placeholder = { Text("e.g.  ^K04\u00AB") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = "Control codes: ^K color, ^B bold, ^U underline (preserved automatically)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun MircColorSwatchGrid(
    selectedCode: Int?,
    onSelect: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (row in 0..1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (col in 0..7) {
                    val code = row * 8 + col
                    val swatchColor = MircPalettes.Full99[code]
                    val isSelected = selectedCode == code
                    val inkColor = if (swatchColor.luminance() > 0.45f) Color.Black else Color.White
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1.15f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(swatchColor)
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(6.dp),
                            )
                            .clickable { onSelect(code) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Selected color $code",
                                tint = inkColor,
                                modifier = Modifier.size(16.dp),
                            )
                        } else {
                            Text(
                                text = code.toString().padStart(2, '0'),
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = inkColor,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesignsAndEffectsTab(
    config: VColorsConfig,
    sampleText: String,
    onUpdate: (VColorsUpdatePayload) -> Unit,
) {
    var selectedCategory by remember { mutableStateOf<VColorsPresetCategory?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    val categoryCounts = remember {
        VColorsPresetCategory.entries.associateWith { cat -> VColorsPresets.byCategory(cat).size }
    }

    val filteredPresets = remember(selectedCategory, searchQuery) {
        val base = if (selectedCategory == null) {
            VColorsPresets.allPresets
        } else {
            VColorsPresets.byCategory(selectedCategory!!)
        }
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) base else base.filter {
            it.displayName.lowercase().contains(q) ||
                it.id.lowercase().contains(q) ||
                it.category.label.lowercase().contains(q)
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        // Filter Chips Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(
                selected = selectedCategory == null,
                onClick = { selectedCategory = null },
                label = { Text("All (${VColorsPresets.allPresets.size})", style = MaterialTheme.typography.labelSmall) },
            )
            VColorsPresetCategory.entries.forEach { cat ->
                val count = categoryCounts[cat] ?: 0
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    label = { Text("${cat.label} ($count)", style = MaterialTheme.typography.labelSmall) },
                )
            }
        }

        // Search Box
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search 91 designs & transformers...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
        )

        // Matrix-OLED Toggle Banner when Matrix is active or Transformers filtered
        if (config.selectedPresetId == "tx_matrix" || selectedCategory == VColorsPresetCategory.TRANSFORMER) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Matrix-OLED Variant",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Emerald (09) & Dark Green (03) on Black (01)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = config.matrixOledVariant,
                    onCheckedChange = { onUpdate(VColorsUpdatePayload(matrixOled = it)) },
                )
            }
        }

        // Preset List
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(filteredPresets, key = { it.id }) { preset ->
                val isSelected = config.mode == VColorsMode.DESIGN && config.selectedPresetId == preset.id
                PresetPreviewRow(
                    preset = preset,
                    sampleText = sampleText,
                    matrixOled = config.matrixOledVariant,
                    isSelected = isSelected,
                    onClick = {
                        onUpdate(
                            VColorsUpdatePayload(
                                mode = VColorsMode.DESIGN.name,
                                selectedPresetId = preset.id,
                            )
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun PresetPreviewRow(
    preset: VColorsPreset,
    sampleText: String,
    matrixOled: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val previewAnnotated = remember(preset.id, sampleText, matrixOled) {
        val previewCfg = VColorsConfig(
            enabled = true,
            mode = VColorsMode.DESIGN,
            selectedPresetId = preset.id,
            matrixOledVariant = matrixOled,
        )
        val raw = VColorsEngine.formatPreview(sampleText, previewCfg)
        MircFormatter.format(raw, defaultFg = StudioPreviewFg, defaultBg = StudioPreviewBg)
    }

    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        tonalElevation = if (isSelected) 3.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(if (isSelected) 2.dp else 1.dp, borderColor, RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = preset.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        Text(
                            text = preset.category.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(StudioPreviewBg)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Text(
                    text = previewAnnotated,
                    color = StudioPreviewFg,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun NickColorTab(
    config: VColorsConfig,
    onUpdate: (VColorsUpdatePayload) -> Unit,
) {
    val nickPreviewAnnotated = remember(
        config.nickWrapEnabled,
        config.nickIncludeRank,
        config.nickPrefix,
        config.nickSuffix,
    ) {
        val sampleRaw = VColorsEngine.wrapChannelNicks(
            text = "Hey VillainBot & BDUser welcome to #bangladesh!",
            bufferName = "#bangladesh",
            channelNicks = SampleChannelNicks,
            nickPrefix = config.nickPrefix,
            nickSuffix = config.nickSuffix,
            includeRankPrefix = config.nickIncludeRank,
        )
        MircFormatter.format(sampleRaw, defaultFg = StudioPreviewFg, defaultBg = StudioPreviewBg)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Enable Nick Auto-Wrap
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Channel Nick Auto-Wrapper",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Automatically highlights active channel member nicknames as you type",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = config.nickWrapEnabled,
                onCheckedChange = { onUpdate(VColorsUpdatePayload(nickWrapEnabled = it)) },
            )
        }

        // Include Rank Prefix
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Include Rank Prefix (@ / % / +)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Prepends the member's channel status symbol inside the wrapper",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = config.nickIncludeRank,
                onCheckedChange = { onUpdate(VColorsUpdatePayload(nickIncludeRank = it)) },
            )
        }

        HorizontalDivider()

        // Quick Wrapper Presets
        Text(
            text = "Quick Wrapper Styles",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val presets = listOf(
                Triple("[Nick]", VColorsConfig.DEFAULT_NICK_PREFIX, VColorsConfig.DEFAULT_NICK_SUFFIX),
                Triple("\u00ABNick\u00BB", "\u000311\u00AB\u000300", "\u000311\u00BB"),
                Triple("(Nick)", "\u000304(\u000315", "\u000304)"),
                Triple("<Nick>", "\u000311<\u000300", "\u000311>"),
                Triple("\u00BBNick\u00AB", "\u000308\u00BB\u000304", "\u000308\u00AB"),
            )
            presets.forEach { (label, pref, suff) ->
                FilterChip(
                    selected = config.nickPrefix == pref && config.nickSuffix == suff,
                    onClick = {
                        onUpdate(VColorsUpdatePayload(nickPrefix = pref, nickSuffix = suff))
                    },
                    label = { Text(label) },
                )
            }
        }

        // Prefix & Suffix Inputs (preserves mIRC control bytes via ^K / ^B / ^U tokens)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = VColorsEngine.encodeEditableMirc(config.nickPrefix),
                onValueChange = {
                    onUpdate(VColorsUpdatePayload(nickPrefix = VColorsEngine.decodeEditableMirc(it)))
                },
                label = { Text("Nick Prefix") },
                placeholder = { Text("^K14[^K04") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = VColorsEngine.encodeEditableMirc(config.nickSuffix),
                onValueChange = {
                    onUpdate(VColorsUpdatePayload(nickSuffix = VColorsEngine.decodeEditableMirc(it)))
                },
                label = { Text("Nick Suffix") },
                placeholder = { Text("^K14]") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = "Control codes: ^K color, ^B bold, ^U underline — or tap a preset chip above",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedButton(
            onClick = {
                onUpdate(
                    VColorsUpdatePayload(
                        nickPrefix = VColorsConfig.DEFAULT_NICK_PREFIX,
                        nickSuffix = VColorsConfig.DEFAULT_NICK_SUFFIX,
                    )
                )
            },
        ) {
            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Reset Default Wrapper")
        }

        // Live Channel Nick Preview
        Text(
            text = "Live Channel Nick Preview (#bangladesh)",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(StudioPreviewBg)
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
                .padding(10.dp),
        ) {
            Text(
                text = nickPreviewAnnotated,
                color = StudioPreviewFg,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
            )
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun EmotionsTab(
    config: VColorsConfig,
    onUpdate: (VColorsUpdatePayload) -> Unit,
    onTryTrigger: (String) -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    var packFilter by remember { mutableStateOf<VColorsEmotionPack?>(null) }

    val filteredEntries = remember(searchQuery, packFilter) {
        val base = when (packFilter) {
            null -> VColorsEmotions.allEntries
            VColorsEmotionPack.CLASSIC -> VColorsEmotions.classicEntries
            VColorsEmotionPack.BDCHAT -> VColorsEmotions.bdchatEntries
        }
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) base else base.filter {
            it.trigger.lowercase().contains(q) ||
                MircFormatter.stripFormatting(it.expansion).lowercase().contains(q)
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        // Pack Toggles
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Classic IRC Pack (${VColorsEmotions.classicEntries.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "brb, wb, lol, ty, np, afk, hi, bye, wow...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = config.emotionsClassicEnabled,
                    onCheckedChange = { onUpdate(VColorsUpdatePayload(emotionsClassicEnabled = it)) },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "BDCHAT / Banglish Pack (${VColorsEmotions.bdchatEntries.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "joss, omk, hhmg, khek, jb, geli, anr...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = config.emotionsBdchatEnabled,
                    onCheckedChange = { onUpdate(VColorsUpdatePayload(emotionsBdchatEnabled = it)) },
                )
            }

            // Filter Chips + Search
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = packFilter == null,
                    onClick = { packFilter = null },
                    label = { Text("All (${VColorsEmotions.allEntries.size})", style = MaterialTheme.typography.labelSmall) },
                )
                FilterChip(
                    selected = packFilter == VColorsEmotionPack.CLASSIC,
                    onClick = { packFilter = VColorsEmotionPack.CLASSIC },
                    label = { Text("Classic (${VColorsEmotions.classicEntries.size})", style = MaterialTheme.typography.labelSmall) },
                )
                FilterChip(
                    selected = packFilter == VColorsEmotionPack.BDCHAT,
                    onClick = { packFilter = VColorsEmotionPack.BDCHAT },
                    label = { Text("BDCHAT (${VColorsEmotions.bdchatEntries.size})", style = MaterialTheme.typography.labelSmall) },
                )
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search triggers (e.g. brb, joss, omk, wow)...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Scrollable Trigger Preview List
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(filteredEntries, key = { it.trigger }) { entry ->
                EmotionPreviewRow(
                    entry = entry,
                    onClick = { onTryTrigger(entry.trigger) },
                )
            }
        }
    }
}

@Composable
private fun EmotionPreviewRow(
    entry: VColorsEmotionEntry,
    onClick: () -> Unit,
) {
    val formatted = remember(entry.trigger) {
        MircFormatter.format(entry.expansion, defaultFg = StudioPreviewFg, defaultBg = StudioPreviewBg)
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(6.dp),
            ) {
                Text(
                    text = entry.trigger,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(StudioPreviewBg)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            ) {
                Text(
                    text = formatted,
                    color = StudioPreviewFg,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
