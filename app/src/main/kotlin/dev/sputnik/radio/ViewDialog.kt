package dev.sputnik.radio

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Every choice takes effect at once, so the listener sees the result behind the dialog. */
@Composable
internal fun ViewDialog(view: ViewOptions, change: (ViewOptions) -> Unit, dismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.view_options)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Choice(R.string.view_grid, "view-grid", view.grid) { change(view.copy(grid = it)) }
                Choice(R.string.view_compact, "view-compact", view.compact) { change(view.copy(compact = it)) }
                Choice(R.string.view_details, "view-details", view.streamDetails) { change(view.copy(streamDetails = it)) }
                Choice(R.string.view_picks_first, "view-picks", view.picksFirst) { change(view.copy(picksFirst = it)) }
                Choice(R.string.view_black, "view-black", view.black) { change(view.copy(black = it)) }
                Choice(R.string.view_calm, "view-calm", view.calm) { change(view.copy(calm = it)) }
                // Offered only where the system can do it; older phones keep Sputnik's own colours without a dead switch.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Choice(R.string.view_wallpaper, "view-wallpaper", view.wallpaper) { change(view.copy(wallpaper = it)) }
                }
                Text(stringResource(R.string.view_info), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun Choice(label: Int, tag: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag).toggleable(checked, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(label), Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** A station as a tile of the grid: logo, name and the star. A long press opens the card, as in the list. */
@Composable
internal fun StationTile(
    station: Station,
    saved: Boolean,
    current: Boolean,
    onSave: () -> Unit,
    onSelect: () -> Unit,
    onDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.clip(RoundedCornerShape(20.dp))
            .background(if (current) colors.secondaryContainer else colors.surface)
            .combinedClickable(
                onClickLabel = stringResource(R.string.play), onClick = onSelect,
                onLongClickLabel = stringResource(R.string.details), onLongClick = onDetails,
            )
            .testTag("tile-${station.id}").padding(start = 12.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.weight(1f).padding(top = 12.dp)) { StationAvatar(station, 48.dp, RoundedCornerShape(16.dp)) }
            FavoriteStar(saved, stringResource(if (saved) R.string.remove else R.string.save, station.name), onSave)
        }
        Text(
            station.name, Modifier.padding(top = 8.dp, end = 12.dp), fontWeight = FontWeight.SemiBold,
            maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}
