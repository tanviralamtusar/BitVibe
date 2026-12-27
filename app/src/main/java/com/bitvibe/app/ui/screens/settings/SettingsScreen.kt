package com.bitvibe.app.ui.screens.settings

import com.bitvibe.app.ui.glass.LocalBottomBarInset
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import android.widget.Toast
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.bitvibe.app.domain.repository.MusicFolder
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitvibe.app.data.repository.SettingsRepository
import com.bitvibe.app.data.update.UpdateState
import com.bitvibe.app.ui.theme.BitVibeCyan
import com.bitvibe.app.ui.theme.TextGrey

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val autoUpdate by viewModel.autoUpdate.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    var showThemeDialog by remember { mutableStateOf(false) }
    var showEqDialog by remember { mutableStateOf(false) }
    var showScaleDialog by remember { mutableStateOf(false) }
    val uiScale by viewModel.uiScale.collectAsStateWithLifecycle()
    val keepScreenOn by viewModel.keepScreenOn.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val batterySaver by viewModel.batterySaver.collectAsStateWithLifecycle()
    val systemPowerSave = com.bitvibe.app.ui.glass.rememberSystemPowerSave()
    // Re-checked whenever the screen comes back, e.g. after the system dialog closes.
    var backgroundAllowed by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        backgroundAllowed = isIgnoringBatteryOptimizations(context)
    }
    val songCount by viewModel.songCount.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val scanning by viewModel.scanning.collectAsStateWithLifecycle()
    val minTrackSeconds by viewModel.minTrackSeconds.collectAsStateWithLifecycle()
    val ignoreVideo by viewModel.ignoreVideo.collectAsStateWithLifecycle()
    var showFoldersDialog by remember { mutableStateOf(false) }
    var showShortTracksDialog by remember { mutableStateOf(false) }

    // Say how many songs a rescan found once it finishes.
    var wasScanning by remember { mutableStateOf(false) }
    var rescanRequested by remember { mutableStateOf(false) }
    LaunchedEffect(scanning) {
        if (rescanRequested && wasScanning && !scanning) {
            rescanRequested = false
            Toast.makeText(context, "Library updated: $songCount songs", Toast.LENGTH_SHORT).show()
        }
        wasScanning = scanning
    }

    // BitVibe is a dark-only design; older "System"/"Light" values fall back to Dark.
    val themeLabel = if (themeMode == SettingsRepository.THEME_BLACK) "Black (AMOLED)" else "Dark"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = 8.dp, bottom = LocalBottomBarInset.current)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Settings,
                contentDescription = null,
                tint = BitVibeCyan,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineLarge,
                color = Color.White
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Settings Groups
        SettingsGroup(title = "Appearance & Audio") {
            SettingsItem(
                icon = Icons.Outlined.Palette,
                title = "Theme",
                subtitle = themeLabel,
                onClick = { showThemeDialog = true }
            )
            SettingsItem(
                icon = Icons.Outlined.FormatSize,
                title = "Display size",
                subtitle = SettingsRepository.UI_SCALES.firstOrNull { it.first == uiScale }?.second
                    ?: "${(uiScale * 100).toInt()}%",
                onClick = { showScaleDialog = true }
            )
            SettingsSwitchItem(
                icon = Icons.Outlined.LightMode,
                title = "Keep screen on",
                subtitle = "While the full player is open",
                checked = keepScreenOn,
                onCheckedChange = { viewModel.setKeepScreenOn(it) }
            )
            SettingsSwitchItem(
                icon = Icons.Outlined.BatterySaver,
                title = "Battery saver",
                subtitle = if (systemPowerSave && !batterySaver) "On now because the phone's battery saver is on"
                    else "No live blur or moving backgrounds. Turns on by itself with the phone's battery saver",
                checked = batterySaver,
                onCheckedChange = { viewModel.setBatterySaver(it) }
            )
            SettingsItem(
                icon = Icons.Outlined.Equalizer,
                title = "Equalizer",
                subtitle = "Adjust audio output",
                onClick = { showEqDialog = true }
            )
        }

        SettingsGroup(title = "Background playback") {
            SettingsItem(
                icon = Icons.Outlined.BatteryChargingFull,
                title = "Play in the background",
                subtitle = if (backgroundAllowed) {
                    "Allowed: music keeps playing with the screen off. On Xiaomi, Oppo or Vivo phones also allow Autostart in App info"
                } else {
                    "Battery optimization may stop the music in the background. Tap to allow"
                },
                onClick = { openBackgroundSettings(context, backgroundAllowed) }
            )
        }

        SettingsGroup(title = "Library") {
            val includedFolders = folders.count { it.included }
            SettingsItem(
                icon = Icons.Outlined.Refresh,
                title = "Rescan",
                subtitle = if (scanning) "Scanning…" else "Folders: $includedFolders, Songs: $songCount",
                onClick = { rescanRequested = true; viewModel.rescan(full = false) }
            )
            SettingsItem(
                icon = Icons.Outlined.Sync,
                title = "Full rescan",
                subtitle = "Has Android re-read your music files first. Use after copying, moving or re-tagging music",
                onClick = { rescanRequested = true; viewModel.rescan(full = true) }
            )
            SettingsItem(
                icon = Icons.Outlined.Folder,
                title = "Music folders",
                subtitle = when {
                    folders.isEmpty() -> "No folders with music found yet"
                    includedFolders == folders.size -> "All ${folders.size} folders"
                    else -> "$includedFolders of ${folders.size} folders"
                },
                onClick = { if (folders.isNotEmpty()) showFoldersDialog = true }
            )
            SettingsItem(
                icon = Icons.Outlined.Timer,
                title = "Ignore short tracks",
                subtitle = if (minTrackSeconds == 0) "Off: every track is kept"
                    else "Shorter than $minTrackSeconds seconds (ringtones, notifications)",
                onClick = { showShortTracksDialog = true }
            )
            SettingsSwitchItem(
                icon = Icons.Outlined.VideocamOff,
                title = "Ignore video tracks",
                subtitle = "Files with a video stream are left out",
                checked = ignoreVideo,
                onCheckedChange = { viewModel.setIgnoreVideo(it) }
            )
        }

        SettingsGroup(title = "Updates") {
            SettingsItem(
                icon = Icons.Outlined.Info,
                title = "Version",
                subtitle = viewModel.updateManager.currentVersionLabel,
                onClick = { }
            )
            if (viewModel.updateManager.canSelfUpdate) {
                SettingsItem(
                    icon = Icons.Outlined.SystemUpdate,
                    title = "Check for updates",
                    subtitle = when (val s = updateState) {
                        UpdateState.Checking -> "Checking…"
                        UpdateState.UpToDate -> "You're on the latest version"
                        is UpdateState.Available -> "Build ${s.update.build} available"
                        is UpdateState.Downloading -> "Downloading build ${s.update.build}… ${(s.progress * 100).toInt()}%"
                        is UpdateState.Ready -> if (s.silent) "Build ${s.update.build} installs when you leave the app"
                            else "Build ${s.update.build} ready to install"
                        is UpdateState.Installing -> "Installing build ${s.update.build}…"
                        else -> "From GitHub Releases"
                    },
                    onClick = {
                        when (val s = updateState) {
                            is UpdateState.Ready -> viewModel.updateManager.installReady()
                            is UpdateState.Available -> viewModel.updateManager.downloadAndInstall(s.update)
                            else -> viewModel.updateManager.checkNow()
                        }
                    }
                )
                SettingsSwitchItem(
                    icon = Icons.Outlined.Autorenew,
                    title = "Auto-update",
                    subtitle = "Download new versions automatically and install them when you leave the app",
                    checked = autoUpdate,
                    onCheckedChange = { viewModel.setAutoUpdate(it) }
                )
            } else {
                SettingsItem(
                    icon = Icons.Outlined.SystemUpdate,
                    title = "Updates",
                    subtitle = "Disabled in debug builds",
                    onClick = { }
                )
            }
        }
    }

    if (showScaleDialog) {
        ChoiceDialog(
            title = "Display size",
            options = SettingsRepository.UI_SCALES,
            selected = uiScale,
            onSelect = {
                viewModel.setUiScale(it)
                showScaleDialog = false
            },
            onDismiss = { showScaleDialog = false }
        )
    }

    if (showFoldersDialog) {
        MusicFoldersDialog(
            folders = folders,
            onSave = {
                viewModel.setIncludedFolders(it)
                showFoldersDialog = false
            },
            onDismiss = { showFoldersDialog = false }
        )
    }

    if (showShortTracksDialog) {
        ChoiceDialog(
            title = "Ignore tracks shorter than",
            options = SettingsRepository.MIN_TRACK_CHOICES,
            selected = minTrackSeconds,
            onSelect = {
                viewModel.setMinTrackSeconds(it)
                showShortTracksDialog = false
            },
            onDismiss = { showShortTracksDialog = false }
        )
    }

    if (showThemeDialog) {
        ThemeSelectionDialog(
            currentTheme = themeMode,
            onThemeSelected = {
                viewModel.setThemeMode(it)
                showThemeDialog = false
            },
            onDismiss = { showThemeDialog = false }
        )
    }

    if (showEqDialog) {
        EqualizerDialog(
            onDismiss = { showEqDialog = false }
        )
    }
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
    val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
    return power.isIgnoringBatteryOptimizations(context.packageName)
}

/**
 * Asks Android to exempt the app from battery optimization; once it is, opens App info instead,
 * where phone makers put their own extra switches (Autostart, per-app battery saver).
 */
@SuppressLint("BatteryLife")
private fun openBackgroundSettings(context: Context, alreadyAllowed: Boolean) {
    val packageUri = Uri.parse("package:${context.packageName}")
    val intents = buildList {
        if (!alreadyAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            add(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri))
            add(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        add(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri))
    }
    for (intent in intents) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (e: ActivityNotFoundException) {
            // Some phones lack a screen; try the next one.
        }
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = BitVibeCyan,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(vertical = 4.dp),
                content = content
            )
        }
    }
}

@Composable
private fun SettingsItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = TextGrey,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextGrey
            )
        }
    }
}

@Composable
private fun SettingsSwitchItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = TextGrey,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextGrey
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = BitVibeCyan
            )
        )
    }
}

@Composable
private fun <T> ChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall, color = Color.White) },
        text = {
            Column {
                options.forEach { (value, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelect(value) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected == value,
                            onClick = { onSelect(value) },
                            colors = RadioButtonDefaults.colors(selectedColor = BitVibeCyan, unselectedColor = TextGrey)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(label, style = MaterialTheme.typography.bodyLarge, color = Color.White)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done", color = BitVibeCyan) } }
    )
}

@Composable
private fun MusicFoldersDialog(
    folders: List<MusicFolder>,
    onSave: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val checked = remember(folders) {
        mutableStateListOf<String>().apply { addAll(folders.filter { it.included }.map { it.path }) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Music folders", style = MaterialTheme.typography.headlineSmall, color = Color.White) },
        text = {
            Column {
                Text(
                    "Songs in unticked folders are left out of your library. New folders are added automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextGrey
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 380.dp)) {
                    items(folders, key = { it.path }) { folder ->
                        val isChecked = folder.path in checked
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { if (isChecked) checked.remove(folder.path) else checked.add(folder.path) }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { if (it) checked.add(folder.path) else checked.remove(folder.path) },
                                colors = CheckboxDefaults.colors(checkedColor = BitVibeCyan, uncheckedColor = TextGrey, checkmarkColor = Color.Black)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${folder.name} (${folder.songCount})",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    folder.path,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextGrey,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(checked.toSet()) }, enabled = checked.isNotEmpty()) {
                Text("Save", color = if (checked.isNotEmpty()) BitVibeCyan else TextGrey)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextGrey) } }
    )
}

@Composable
private fun ThemeSelectionDialog(
    currentTheme: Int,
    onThemeSelected: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val themes = listOf(
        SettingsRepository.THEME_DARK to "Dark",
        SettingsRepository.THEME_BLACK to "Black (AMOLED)"
    )
    val selectedTheme = if (currentTheme == SettingsRepository.THEME_BLACK) currentTheme else SettingsRepository.THEME_DARK
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text("Select Theme", style = MaterialTheme.typography.headlineSmall, color = Color.White)
        },
        text = {
            Column {
                themes.forEach { (mode, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onThemeSelected(mode) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedTheme == mode,
                            onClick = { onThemeSelected(mode) },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = BitVibeCyan,
                                unselectedColor = TextGrey
                            )
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = Color.White
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = BitVibeCyan)
            }
        }
    )
}

@Composable
private fun EqualizerDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text("Equalizer", style = MaterialTheme.typography.headlineSmall, color = Color.White)
        },
        text = {
            Text(
                "Open the player and tap Equalizer, next to Speed.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextGrey
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("OK", color = BitVibeCyan)
            }
        }
    )
}
