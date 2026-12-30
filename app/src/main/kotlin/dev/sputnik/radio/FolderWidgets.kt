package dev.sputnik.radio

import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Collections of the favorites: one chip each, and the tools for the chosen one right below. */
@Composable
internal fun FolderBar(shelves: Shelves, chosen: Int?, model: RadioModel) {
    var naming by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Folder?>(null) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(
            selected = chosen == null, onClick = { model.showFolder(null) },
            label = { Text(stringResource(R.string.all_favorites)) }, modifier = Modifier.testTag("folder-all"),
        )
        shelves.folders.forEach { folder ->
            FilterChip(
                selected = folder.id == chosen, onClick = { model.showFolder(folder.id) },
                label = { Text(folder.name, maxLines = 1) }, modifier = Modifier.testTag("folder-${folder.id}"),
            )
        }
        AssistChip(
            onClick = { naming = true }, label = { Text(stringResource(R.string.new_folder)) },
            leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(18.dp)) }, modifier = Modifier.testTag("newFolder"),
        )
    }
    shelves.folders.find { it.id == chosen }?.let { folder ->
        // One labelled button instead of a row of four that ran off the screen.
        var tools by remember(folder.id) { mutableStateOf(false) }
        fun then(action: () -> Unit): () -> Unit = { tools = false; action() }
        Box {
            TextButton(onClick = { tools = true }, modifier = Modifier.heightIn(min = 48.dp).testTag("folderTools")) {
                Icon(painterResource(R.drawable.tune), null, Modifier.size(18.dp))
                Text(stringResource(R.string.folder_tools, folder.name), Modifier.padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            DropdownMenu(expanded = tools, onDismissRequest = { tools = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.rename_short)) }, onClick = then { renaming = folder }, modifier = Modifier.testTag("renameFolder"))
                DropdownMenuItem(text = { Text(stringResource(R.string.move_earlier)) }, onClick = then { model.moveFolder(folder.id, -1) }, modifier = Modifier.testTag("folderEarlier"))
                DropdownMenuItem(text = { Text(stringResource(R.string.move_later)) }, onClick = then { model.moveFolder(folder.id, 1) }, modifier = Modifier.testTag("folderLater"))
                DropdownMenuItem(text = { Text(stringResource(R.string.delete_folder)) }, onClick = then { model.deleteFolder(folder.id) }, modifier = Modifier.testTag("deleteFolder"))
            }
        }
    }
    if (naming) RenameDialog("", { model.createFolder(it); naming = false }, R.string.new_folder) { naming = false }
    renaming?.let { folder ->
        RenameDialog(folder.name, { model.renameFolder(folder.id, it); renaming = null }, R.string.rename_folder) { renaming = null }
    }
}

/** What can be done with one favorite: keep it on top, move it, sort it into collections, rename an own station. */
@Composable
internal fun FavoriteActions(station: Station, shelves: Shelves, model: RadioModel, rename: () -> Unit, remove: () -> Unit, close: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(R.string.details)) },
        onClick = { model.showCard(station); close() }, modifier = Modifier.testTag("details"),
    )
    var folders by remember { mutableStateOf(false) }
    val pinned = station.id in shelves.pinned
    fun then(action: () -> Unit): () -> Unit = { action(); close() }
    DropdownMenuItem(
        text = { Text(stringResource(if (pinned) R.string.unpin else R.string.pin)) },
        onClick = then { model.pin(station.id) }, modifier = Modifier.testTag("pin"),
    )
    DropdownMenuItem(
        text = { Text(stringResource(R.string.move_up)) },
        onClick = then { model.moveFavorite(station.id, -1) }, modifier = Modifier.testTag("moveUp"),
    )
    DropdownMenuItem(
        text = { Text(stringResource(R.string.move_down)) },
        onClick = then { model.moveFavorite(station.id, 1) }, modifier = Modifier.testTag("moveDown"),
    )
    if (shelves.folders.isNotEmpty()) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.folders)) }, onClick = { folders = true }, modifier = Modifier.testTag("chooseFolders"),
        )
    }
    if (station.isCustom) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.rename_station, station.name)) }, onClick = then(rename),
            modifier = Modifier.testTag("renameStation"),
        )
    }
    DropdownMenuItem(
        text = { Text(stringResource(R.string.car_drop)) }, onClick = then(remove), modifier = Modifier.testTag("removeFavorite"),
    )
    if (folders) {
        AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.folders)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    shelves.folders.forEach { folder ->
                        val inside = station.id in folder.stationIds
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("inFolder-${folder.id}")
                                .toggleable(inside, role = Role.Checkbox) { model.toggleInFolder(folder.id, station.id) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(inside, onCheckedChange = null)
                            Text(folder.name, Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = close, modifier = Modifier.testTag("foldersDone")) { Text(stringResource(R.string.close)) } },
        )
    }
}
