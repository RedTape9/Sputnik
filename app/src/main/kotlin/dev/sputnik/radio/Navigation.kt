package dev.sputnik.radio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date

/** The places of the app, always in reach at the bottom. */
internal enum class Place(val label: Int, val icon: Int, val chosen: Int, val tag: String) {
    START(R.string.place_start, R.drawable.place_start, R.drawable.place_start_on, "placeStart"),
    SEARCH(R.string.place_search, R.drawable.place_search, R.drawable.place_search, "placeSearch"),
    LIBRARY(R.string.place_library, R.drawable.place_library, R.drawable.place_library_on, "placeLibrary"),
}

@Composable
internal fun PlaceBar(here: Place?, go: (Place) -> Unit) {
    val colours = MaterialTheme.colorScheme
    Surface(color = colours.surface) {
        Column(Modifier.navigationBarsPadding()) {
            HorizontalDivider(color = colours.outlineVariant)
            Row(Modifier.fillMaxWidth().heightIn(min = 66.dp).testTag("placeBar"), verticalAlignment = Alignment.CenterVertically) {
                Place.entries.forEach { place ->
                    val chosen = place == here
                    Column(
                        Modifier.weight(1f).selectable(chosen, role = Role.Tab) { go(place) }.heightIn(min = 66.dp).padding(horizontal = 2.dp, vertical = 6.dp).testTag(place.tag),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                    ) {
                        val colour = if (chosen) colours.onSurface else colours.onSurfaceVariant
                        Box(Modifier.size(58.dp, 30.dp).background(if (chosen) colours.secondaryContainer else Color.Transparent, CircleShape), Alignment.Center) {
                            Icon(painterResource(if (chosen) place.chosen else place.icon), null, Modifier.size(24.dp), tint = colour)
                        }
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

/** A setting that is simply on or off and is turned right where it stands. */
internal class Turn(val on: Boolean, val turn: (Boolean) -> Unit)

/** Every tool of the app on one page, grouped by what it is about. Each says how it is set, so nothing has to be opened to find out. */
@Composable
internal fun SettingsPage(
    back: () -> Unit,
    onLanguage: (String) -> Unit,
    values: Map<Setting, String>,
    switches: Map<Setting, Turn>,
    open: (Setting) -> Unit,
    modifier: Modifier = Modifier,
) {
    var languages by remember { mutableStateOf(false) }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back, modifier = Modifier.testTag("settingsBack")) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.podcast_back)) }
            Text(stringResource(R.string.settings), Modifier.padding(start = 4.dp), style = MaterialTheme.typography.headlineSmall)
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp).testTag("settingsPage"), horizontalAlignment = Alignment.CenterHorizontally) {
            Setting.entries.groupBy { it.group }.forEach { (group, settings) ->
                Column(Modifier.widthIn(max = ContentWidth).fillMaxWidth().padding(horizontal = 16.dp)) {
                    Text(stringResource(group), Modifier.padding(start = 8.dp, top = 16.dp, bottom = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface) {
                        Column {
                            settings.forEachIndexed { index, setting ->
                                if (index > 0) HorizontalDivider(Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant)
                                SettingRow(setting, values[setting].orEmpty(), switches[setting]) { if (setting == Setting.LANGUAGE) languages = true else open(setting) }
                            }
                        }
                    }
                }
            }
        }
    }
    if (languages) LanguageDialog(onLanguage) { languages = false }
}

internal enum class Setting(val group: Int, val label: Int, val icon: Int, val tag: String) {
    EVEN(R.string.settings_listening, R.string.even_sound, R.drawable.even_sound, "evenSoundRow"),
    NEWS(R.string.settings_listening, R.string.hour_news, R.drawable.genre_news, "soundNews"),
    ALARMS(R.string.settings_listening, R.string.alarms, R.drawable.alarm, "alarms"),
    NETWORK(R.string.settings_listening, R.string.network, R.drawable.network, "network"),
    CAR(R.string.settings_listening, R.string.car, R.drawable.car, "car"),
    PODCASTS(R.string.podcasts, R.string.podcast_settings, R.drawable.download, "podcastSettings"),
    THEME(R.string.settings_app, R.string.dark_design, R.drawable.dark_mode, "theme"),
    VIEW(R.string.settings_app, R.string.view_options, R.drawable.tune, "viewOptions"),
    LANGUAGE(R.string.settings_app, R.string.language, R.drawable.language, "language"),
    HISTORY(R.string.settings_data, R.string.history, R.drawable.history, "history"),
    TRANSFER(R.string.settings_data, R.string.transfer, R.drawable.transfer, "transfer"),
    SITES(R.string.settings_data, R.string.site_info, R.drawable.website, "siteInfo"),
    SECURITY(R.string.settings_data, R.string.settings_security, R.drawable.shield, "security"),
    WARNINGS(R.string.settings_data, R.string.warnings_menu, R.drawable.warning, "officialWarnings"),
    PRIVACY(R.string.settings_data, R.string.privacy, R.drawable.stop_circle, "privacy"),
    HELP(R.string.settings_about, R.string.help, R.drawable.info, "help"),
}

/** How everything is set right now, in the few words shown below each name. */
@Composable
internal fun settingValues(playback: Playback, state: RadioState, due: Due?, news: NewsSwitch, warnings: WarningState): Map<Setting, String> {
    val locale = LocalConfiguration.current.locales[0]
    val off = stringResource(R.string.value_off)
    val wish = playback.news
    val rules = playback.profiles
    return mapOf(
        Setting.EVEN to stringResource(R.string.even_sound_short),
        Setting.NEWS to if (!wish.on) off else stringResource(R.string.news_value, wish.station?.name ?: stringResource(R.string.value_on), wish.minutes),
        Setting.ALARMS to (due?.let { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date.from(it.at)) } ?: off),
        Setting.NETWORK to if (rules.wifiOnly) stringResource(R.string.data_wifi_only)
        else stringResource(R.string.data_everywhere, stringResource(rules.wifi.mode.label), stringResource(rules.mobile.mode.label)),
        Setting.CAR to stringResource(R.string.car_value),
        Setting.PODCASTS to stringResource(R.string.podcast_settings_value),
        Setting.THEME to stringResource(if (state.dark == null) R.string.theme_system else if (state.dark) R.string.value_on else R.string.value_off),
        Setting.VIEW to stringResource(R.string.view_value),
        Setting.LANGUAGE to locale.getDisplayLanguage(locale).replaceFirstChar(Char::uppercase),
        Setting.HISTORY to stringResource(R.string.history_value),
        Setting.TRANSFER to stringResource(R.string.transfer_value),
        Setting.SITES to stringResource(R.string.site_info_what),
        Setting.SECURITY to stringResource(if (state.plainStreams) R.string.plain_too else R.string.secure_only),
        Setting.WARNINGS to (warnings.district?.name ?: stringResource(R.string.warnings_value)),
        Setting.PRIVACY to stringResource(R.string.privacy_value),
        Setting.HELP to stringResource(R.string.help_value),
    )
}

@Composable
private fun SettingRow(setting: Setting, value: String, turn: Turn?, open: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .then(if (turn != null) Modifier.toggleable(turn.on, role = Role.Switch, onValueChange = turn.turn) else Modifier.clickable(role = Role.Button, onClick = open))
            .heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 8.dp).testTag(setting.tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(setting.icon), null, Modifier.size(24.dp))
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(stringResource(setting.label), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            if (value.isNotEmpty()) Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (turn != null) Switch(checked = turn.on, onCheckedChange = null)
        else Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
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

