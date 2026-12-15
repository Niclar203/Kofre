package io.github.niclar203.kofre.ui

import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.ColumnScope
import androidx.annotation.PluralsRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTimeFilled
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.RECENT_VIDEOS
import io.github.niclar203.kofre.core.Album
import io.github.niclar203.kofre.core.AlbumSort
import io.github.niclar203.kofre.core.FolderNames
import io.github.niclar203.kofre.core.GalleryOrganizer
import io.github.niclar203.kofre.core.GallerySort
import io.github.niclar203.kofre.core.MediaFile

/** Name to show. The root of each storage is called "0" or "1A2B-3C4D", which means nothing to anyone. */
@Composable
fun folderTitle(folder: String): String = when {
    folder == RECENT_VIDEOS -> stringResource(R.string.recent)
    Regex("/storage/emulated/\\d+").matches(folder) -> stringResource(R.string.storage_internal)
    Regex("/storage/[^/]+").matches(folder) -> stringResource(R.string.storage_sd)
    else -> folder.substringAfterLast('/')
}

/** Top bar button that switches between the normal view and the folder view. */
@Composable
fun FolderToggle(on: Boolean, @StringRes label: Int, onChange: (Boolean) -> Unit) = IconToggleButton(
    on, onChange,
    colors = IconButtonDefaults.iconToggleButtonColors(
        checkedContainerColor = MaterialTheme.colorScheme.primaryContainer, checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ),
) { Icon(Icons.Rounded.Folder, stringResource(label)) }

/** List of the folders that have videos, with how many each one holds. */
@Composable
fun VideoFolders(folders: List<Album>, sort: AlbumSort, list: LazyGridState, actions: GalleryActions, onDelete: (List<MediaFile>) -> Unit) =
    FolderList(folders, R.plurals.videos_count, sort, list, { s -> actions.changeView { it.copy(folderSort = s) } }, actions.openAlbum) { folder, close ->
        DropdownMenuItem({ Text(stringResource(R.string.play_all)) }, {
            close()
            // By name, so a series' episodes come in order.
            val videos = GalleryOrganizer.sort(folder.items, GallerySort.NAME, descending = false)
            actions.open(videos.first(), videos)
        })
        DropdownMenuItem({ Text(stringResource(R.string.to_audio)) }, { close(); actions.convert(folder.items) })
        DropdownMenuItem({ Text(stringResource(R.string.show_in_files)) }, { close(); actions.showInFiles(folder.folder) })
        DropdownMenuItem({ Text(stringResource(R.string.album_hide)) }, { close(); actions.hideAlbum(folder.folder) })
        DropdownMenuItem({ Text(stringResource(R.string.delete_videos)) }, { close(); onDelete(folder.items) })
    }

/** Folders with something inside, "Recent" at the top and a menu on each one. [spoken]: how the count is read aloud. */
@Composable
fun FolderList(
    folders: List<Album>, @PluralsRes spoken: Int, sort: AlbumSort, list: LazyGridState, onSort: (AlbumSort) -> Unit, onOpen: (String) -> Unit,
    menuItems: @Composable ColumnScope.(Album, close: () -> Unit) -> Unit,
) {
    // Those with the same name in different places show underneath where they are from.
    val origins = remember(folders) { FolderNames.origins(folders.map { it.folder }) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                pluralStringResource(R.plurals.folders_count, folders.size, folders.size).uppercase(), Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box {
                var menu by remember { mutableStateOf(false) }
                IconButton({ menu = true }) { Icon(Icons.Rounded.SwapVert, stringResource(R.string.sort_folders)) }
                DropdownMenu(menu, { menu = false }) {
                    AlbumSort.entries.forEach { s ->
                        DropdownMenuItem(
                            { Text(stringResource(s.label)) }, { menu = false; onSort(s) },
                            trailingIcon = { if (s == sort) Icon(Icons.Rounded.Check, stringResource(R.string.selected)) },
                        )
                    }
                }
            }
        }
        // On a tablet two columns fit; on the phone there is just one.
        LazyVerticalGrid(GridCells.Adaptive(360.dp), Modifier.fillMaxSize(), list, PaddingValues(bottom = 24.dp)) {
            item(key = RECENT_VIDEOS) {
                Line(stringResource(R.string.recent), null, spoken, Modifier.clickable { onOpen(RECENT_VIDEOS) }, recent = true)
            }
            items(folders, key = { it.folder }) { FolderLine(it, origins[it.folder], spoken, onOpen, menuItems) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderLine(folder: Album, origin: FolderNames.Origin?, @PluralsRes spoken: Int, onOpen: (String) -> Unit, menuItems: @Composable ColumnScope.(Album, close: () -> Unit) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val name = folderTitle(folder.folder)
    val from = origin?.let { o -> (listOfNotNull(o.storage?.let { folderTitle(it) }) + o.parents).joinToString(" › ") }
    Line(
        name, folder.items.size, spoken,
        Modifier.combinedClickable(onLongClickLabel = stringResource(R.string.options), onLongClick = { menu = true }) { onOpen(folder.folder) },
        from = from,
    ) {
        Box {
            IconButton({ menu = true }) {
                Icon(Icons.Rounded.MoreVert, stringResource(R.string.options_of, name), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(menu, { menu = false }) { menuItems(folder) { menu = false } }
        }
    }
}

@Composable
private fun Line(name: String, count: Int?, @PluralsRes spokenCount: Int, modifier: Modifier, from: String? = null, recent: Boolean = false, trailing: @Composable () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 58.dp).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box {
            Icon(Icons.Rounded.Folder, null, Modifier.size(44.dp), tint = if (LocalPoster.current == null) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary)
            if (recent) Icon(
                Icons.Rounded.AccessTimeFilled, null,
                Modifier.align(Alignment.BottomStart).padding(bottom = 5.dp).size(20.dp).background(MaterialTheme.colorScheme.background, CircleShape).padding(1.dp),
                tint = if (LocalPoster.current == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        }
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                // Long names are cut in the middle: the end usually says the quality or the episode.
                Text(name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                if (count != null) {
                    val spoken = pluralStringResource(spokenCount, count, count)
                    Text(
                        "$count", Modifier.semantics { contentDescription = spoken }, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    )
                }
            }
            // Cut at the start: what tells one folder from another is what is closest to it.
            if (from != null) Text(
                from, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.StartEllipsis,
            )
        }
        trailing()
    }
}
