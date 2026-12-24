package dev.sputnik.radio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The four places of the app, always in reach at the bottom. */
internal enum class Place(val label: Int, val icon: Int, val tag: String) {
    START(R.string.place_start, R.drawable.place_start, "placeStart"),
    LIBRARY(R.string.place_library, R.drawable.place_library, "placeLibrary"),
    SEARCH(R.string.place_search, R.drawable.place_search, "placeSearch"),
    SETTINGS(R.string.settings, R.drawable.place_settings, "settings"),
}

@Composable
internal fun PlaceBar(here: Place?, go: (Place) -> Unit) {
    val colours = MaterialTheme.colorScheme
    Surface(color = colours.surface) {
        Column(Modifier.navigationBarsPadding()) {
            HorizontalDivider(color = colours.outlineVariant)
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).testTag("placeBar"), verticalAlignment = Alignment.CenterVertically) {
                Place.entries.forEach { place ->
                    val chosen = place == here
                    Column(
                        Modifier.weight(1f).selectable(chosen, role = Role.Tab) { go(place) }.heightIn(min = 60.dp).padding(horizontal = 2.dp, vertical = 6.dp).testTag(place.tag),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                    ) {
                        val colour = if (chosen) colours.onSurface else colours.onSurfaceVariant
                        Icon(painterResource(place.icon), null, Modifier.size(24.dp), tint = colour)
                        Text(
                            stringResource(place.label), color = colour, fontWeight = if (chosen) FontWeight.ExtraBold else FontWeight.SemiBold,
                            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                            autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 12.sp, stepSize = 0.5.sp),
                        )
                    }
                }
            }
        }
    }
}

/** Every tool of the app on one page, grouped by what it is about. */
@Composable
internal fun SettingsPage(
    dark: Boolean,
    onTheme: () -> Unit,
    onLanguage: (String) -> Unit,
    open: (Setting) -> Unit,
    modifier: Modifier = Modifier,
) {
    var languages by remember { mutableStateOf(false) }
    Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp).testTag("settingsPage"), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.settings), Modifier.widthIn(max = ContentWidth).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp), style = MaterialTheme.typography.headlineSmall)
        Setting.entries.groupBy { it.group }.forEach { (group, settings) ->
            Column(Modifier.widthIn(max = ContentWidth).fillMaxWidth().padding(horizontal = 20.dp)) {
                Text(stringResource(group), Modifier.padding(top = 20.dp, bottom = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface) {
                    Column {
                        settings.forEachIndexed { index, setting ->
                            if (index > 0) HorizontalDivider(Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant)
                            val light = setting == Setting.THEME && dark
                            SettingRow(setting, if (light) R.string.theme_light else setting.label, if (light) R.drawable.light_mode else setting.icon) {
                                when (setting) {
                                    Setting.THEME -> onTheme()
                                    Setting.LANGUAGE -> languages = true
                                    else -> open(setting)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (languages) LanguageDialog(onLanguage) { languages = false }
}

internal enum class Setting(val group: Int, val label: Int, val icon: Int?, val tag: String) {
    NETWORK(R.string.settings_playback, R.string.network, R.drawable.network, "network"),
    SOUND(R.string.settings_playback, R.string.sound_news, R.drawable.music_note, "soundNews"),
    ALARMS(R.string.settings_playback, R.string.alarms, R.drawable.alarm, "alarms"),
    ADD(R.string.settings_stations, R.string.add_station, null, "addStation"),
    HISTORY(R.string.settings_stations, R.string.history, R.drawable.history, "history"),
    TRANSFER(R.string.settings_stations, R.string.transfer, R.drawable.transfer, "transfer"),
    PODCASTS(R.string.podcasts, R.string.podcast_settings, R.drawable.download, "podcastSettings"),
    THEME(R.string.settings_look, R.string.theme_dark, R.drawable.dark_mode, "theme"),
    VIEW(R.string.settings_look, R.string.view_options, R.drawable.tune, "viewOptions"),
    LANGUAGE(R.string.settings_look, R.string.language, R.drawable.language, "language"),
    SECURITY(R.string.settings_security, R.string.plain_streams, null, "security"),
    WARNINGS(R.string.settings_security, R.string.warnings_menu, R.drawable.warning, "officialWarnings"),
    PRIVACY(R.string.settings_about, R.string.privacy, R.drawable.shield, "privacy"),
    HELP(R.string.settings_about, R.string.help, null, "help"),
}

@Composable
private fun SettingRow(setting: Setting, label: Int, icon: Int?, open: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp).testTag(setting.tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = MaterialTheme.colorScheme.onSurface
        when {
            icon != null -> Icon(painterResource(icon), null, Modifier.size(24.dp), tint = tint)
            setting == Setting.ADD -> Icon(Icons.Default.Add, null, tint = tint)
            setting == Setting.SECURITY -> Icon(Icons.Default.Lock, null, tint = tint)
            else -> Icon(Icons.Default.Info, null, tint = tint)
        }
        Text(stringResource(label), Modifier.weight(1f).padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun LanguageDialog(onLanguage: (String) -> Unit, dismiss: () -> Unit) {
    val choices = listOf("" to stringResource(R.string.system), "ru" to "Русский", "en" to "English", "de" to "Deutsch")
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.language)) },
        text = {
            Column {
                choices.forEach { (tag, label) ->
                    TextButton(onClick = { dismiss(); onLanguage(tag) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("language-$tag")) {
                        Text(label, Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.close)) } },
    )
}

/** What the listener collected besides favorite stations. Two by two, so the stations below stay in sight. */
@Composable
internal fun LibraryEntries(downloads: Int, transcripts: Int, songs: Int, open: (PodcastRoute) -> Unit, showSongs: () -> Unit, showHistory: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LibraryTile(R.string.downloaded, R.drawable.downloaded, downloads, "libraryDownloads") { open(PodcastRoute.Downloads) }
            LibraryTile(R.string.transcripts, R.drawable.transcript, transcripts, "libraryTranscripts") { open(PodcastRoute.Transcripts) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LibraryTile(R.string.library_songs, R.drawable.music_note, songs, "librarySongs", showSongs)
            LibraryTile(R.string.library_heard, R.drawable.history, 0, "libraryHeard", showHistory)
        }
    }
}

@Composable
private fun RowScope.LibraryTile(label: Int, icon: Int, count: Int, tag: String, open: () -> Unit) {
    Surface(onClick = open, modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag(tag), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), null, Modifier.size(20.dp))
            Column(Modifier.padding(start = 10.dp)) {
                Text(
                    stringResource(label), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 14.sp, stepSize = 0.5.sp),
                )
                if (count > 0) Text("$count", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
