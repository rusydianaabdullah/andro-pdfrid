package id.larus.pdf.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.text.format.DateUtils
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import id.larus.pdf.R
import id.larus.pdf.files.FileItem
import id.larus.pdf.files.FileKind
import id.larus.pdf.files.FilesView
import id.larus.pdf.files.Outline
import id.larus.pdf.files.OutlineRow
import id.larus.pdf.files.Place
import id.larus.pdf.files.PlaceLabel
import id.larus.pdf.files.Placement
import id.larus.pdf.files.SortBy
import id.larus.pdf.files.Storage
import kotlinx.coroutines.delay
import java.io.File

/**
 * Somewhere on screen that stands for a folder. [item] is set for files and folders in the
 * listing, which can also be tapped and picked up; the shortcuts and path bar only receive.
 */
private class Target(val bounds: Rect, val folder: File, val item: FileItem?)

private data class Drag(val files: List<File>, val at: Offset)

/** A folder's size, and how much of the folder on screen it accounts for. */
private data class Usage(val bytes: Long, val share: Float)

private data class Drop(val files: List<File>, val folder: File)

@Composable
fun FilesScreen(
    viewModel: FilesViewModel,
    onOpenPdf: (File) -> Unit,
    onEditText: (File) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current

    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    LaunchedEffect(state.message) {
        state.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.messageShown()
        }
    }

    if (state.hasAccess) {
        Browser(state, viewModel, onOpenPdf, onEditText)
    } else {
        AccessPrompt(onAnswered = viewModel::refresh)
    }
}

@Composable
private fun Browser(
    state: FilesState,
    viewModel: FilesViewModel,
    onOpenPdf: (File) -> Unit,
    onEditText: (File) -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    // Everything a finger can land on registers itself here. The gesture belongs to the
    // screen rather than to a row, because a row scrolled away mid-drag would take the drag
    // with it.
    val targets = remember { mutableStateMapOf<String, Target>() }
    var contentBounds by remember { mutableStateOf(Rect.Zero) }
    var drag by remember { mutableStateOf<Drag?>(null) }
    var drop by remember { mutableStateOf<Drop?>(null) }
    var looking by rememberSaveable { mutableStateOf<String?>(null) }
    var isNaming by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<File?>(null) }
    var deleting by remember { mutableStateOf<List<File>?>(null) }

    val rows = remember(
        state.folder, state.listings, state.expanded, state.sortBy, state.showHidden,
        state.folderSizes,
    ) {
        val own = state.listings[state.folder.path]?.items.orEmpty()
        // Folders are sorted by size only once all of them are known, or rows would jump
        // from under the finger as each answer came in.
        val isMeasured = own.all { !it.isFolder || it.path in state.folderSizes }
        Outline.rows(
            state.folder.path, state.listings, state.expanded, state.sortBy, state.showHidden,
            if (isMeasured) state.folderSizes else emptyMap(),
        )
    }
    val listing = state.listings[state.folder.path]
    val totalSize = remember(listing, state.folderSizes) {
        listing?.items.orEmpty().sumOf { state.folderSizes[it.path] ?: it.size }
    }

    fun usageOf(row: OutlineRow): Usage? =
        state.folderSizes[row.item.path]?.takeIf { row.depth == 0 && !row.item.isEmpty }?.let {
            Usage(bytes = it, share = if (totalSize == 0L) 0f else it.toFloat() / totalSize)
        }

    fun folderAt(at: Offset): File? =
        targets.values.firstOrNull { it.bounds.contains(at) }?.folder
            ?: state.folder.takeIf { contentBounds.contains(at) }

    /** Whether letting go here would do anything; otherwise nothing should light up. */
    fun accepts(folder: File, files: List<File>) =
        files.any { it.parentFile != folder } && files.all { !folder.startsWith(it) }

    val hovered = drag?.let { current ->
        folderAt(current.at)?.takeIf { accepts(it, current.files) }
    }

    fun open(item: FileItem) = when {
        item.isFolder -> viewModel.openFolder(item.file)
        item.kind == FileKind.Pdf -> onOpenPdf(item.file)
        canPreview(item) -> looking = item.path
        else -> if (openElsewhere(context, item.file)) Unit else {
            viewModel.show(R.string.files_no_app)
        }
    }

    val onTap by rememberUpdatedState { item: FileItem ->
        if (state.selection.isEmpty()) open(item) else viewModel.toggleSelected(item.path)
    }
    val onDragStart by rememberUpdatedState { item: FileItem, at: Offset ->
        val picked = state.selection + item.path
        drag = Drag(Outline.topLevel(picked.map(::File)), at)
    }
    val onDrop by rememberUpdatedState {
        val current = drag
        if (current != null && hovered != null) drop = Drop(current.files, hovered)
        drag = null
    }

    BackHandler(enabled = state.selection.isNotEmpty()) { viewModel.clearSelection() }
    BackHandler(enabled = state.selection.isEmpty() && state.folder != state.root) {
        viewModel.goUp()
    }

    LaunchedEffect(state.folder) {
        listState.scrollToItem(0)
        gridState.scrollToItem(0)
    }

    // Holding a drag over a folder opens it, so a file can be carried anywhere in one go.
    LaunchedEffect(hovered) {
        val folder = hovered ?: return@LaunchedEffect
        if (folder == state.folder) return@LaunchedEffect
        delay(SPRING_OPEN_MS)
        val isRow = rows.any { it.item.file == folder }
        when {
            state.view == FilesView.Grid || !isRow -> viewModel.openFolder(folder)
            folder.path !in state.expanded -> viewModel.toggleExpanded(folder)
        }
    }

    val edge = contentBounds.height * 0.12f
    val scrollStep = drag?.at?.takeIf(contentBounds::contains)?.let { at ->
        when {
            at.y < contentBounds.top + edge -> -SCROLL_STEP_PX
            at.y > contentBounds.bottom - edge -> SCROLL_STEP_PX
            else -> 0f
        }
    } ?: 0f
    LaunchedEffect(scrollStep) {
        while (scrollStep != 0f) {
            withFrameNanos { }
            if (state.view == FilesView.List) {
                listState.scrollBy(scrollStep)
            } else {
                gridState.scrollBy(scrollStep)
            }
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            TitleBar(
                state = state,
                title = state.places.firstOrNull { it.file == state.folder }?.title()
                    ?: state.folder.name,
                onUp = { viewModel.goUp() },
                onView = viewModel::setView,
                onSort = viewModel::setSort,
                onHidden = viewModel::toggleHidden,
                onNewFolder = { isNaming = true },
                onSelectAll = { viewModel.selectAll(rows.map { it.item.path }) },
            )
            PlaceStrip(state.places, state.folder, hovered, targets, viewModel::openFolder)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onGloballyPositioned { contentBounds = it.boundsInRoot() }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            fun onScreen(position: Offset) = position + contentBounds.topLeft
                            val item = targets.values
                                .firstOrNull {
                                    it.item != null && it.bounds.contains(onScreen(down.position))
                                }
                                ?.item
                            var isHeld = false
                            val up = try {
                                withTimeout(viewConfiguration.longPressTimeoutMillis) {
                                    waitForUpOrCancellation()
                                }
                            } catch (_: PointerEventTimeoutCancellationException) {
                                isHeld = true
                                null
                            }
                            if (item == null) return@awaitEachGesture
                            if (!isHeld) {
                                if (up != null) {
                                    up.consume()
                                    onTap(item)
                                }
                                return@awaitEachGesture
                            }

                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.select(item.path)
                            try {
                                while (true) {
                                    // Taken on the way down the tree, before the list below can
                                    // mistake the drag for a scroll.
                                    val change = awaitPointerEvent(PointerEventPass.Initial)
                                        .changes.firstOrNull { it.id == down.id } ?: break
                                    val hasMoved = (change.position - down.position)
                                        .getDistance() > viewConfiguration.touchSlop
                                    change.consume()
                                    if (!change.pressed) {
                                        onDrop()
                                        break
                                    }
                                    val at = onScreen(change.position)
                                    if (drag != null) {
                                        drag = drag?.copy(at = at)
                                    } else if (hasMoved) {
                                        onDragStart(item, at)
                                    }
                                }
                            } finally {
                                drag = null
                            }
                        }
                    },
            ) {
                when {
                    listing == null -> SlowLoading()
                    !listing.readable -> Notice(R.string.files_unreadable)
                    rows.isEmpty() -> Notice(R.string.files_empty)
                    state.view == FilesView.List -> LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        itemsIndexed(rows, key = { _, row -> row.item.path }) { index, row ->
                            ListRow(
                                row = row,
                                usage = usageOf(row),
                                isStriped = index % 2 == 1,
                                isExpanded = row.item.path in state.expanded,
                                isSelected = row.item.path in state.selection,
                                isHovered = hovered == row.item.file,
                                onToggle = { viewModel.toggleExpanded(row.item.file) },
                                modifier = Modifier
                                    .itemTarget(row.item, targets)
                                    .itemSemantics(
                                        isSelected = row.item.path in state.selection,
                                        onOpen = { onTap(row.item) },
                                        onSelect = { viewModel.toggleSelected(row.item.path) },
                                    ),
                            )
                            ForgetTarget(itemKey(row.item), targets)
                        }
                    }
                    else -> LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 96.dp),
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(10.dp),
                    ) {
                        items(rows, key = { it.item.path }) { row ->
                            GridCell(
                                item = row.item,
                                usage = usageOf(row),
                                isSelected = row.item.path in state.selection,
                                isHovered = hovered == row.item.file,
                                modifier = Modifier
                                    .itemTarget(row.item, targets)
                                    .itemSemantics(
                                        isSelected = row.item.path in state.selection,
                                        onOpen = { onTap(row.item) },
                                        onSelect = { viewModel.toggleSelected(row.item.path) },
                                    ),
                            )
                            ForgetTarget(itemKey(row.item), targets)
                        }
                    }
                }
            }

            state.progress?.let { ProgressBar(it, viewModel::cancelOperation) }
            if (state.selection.isNotEmpty()) {
                SelectionActions(
                    count = state.selection.size,
                    onCopy = { viewModel.putOnClipboard(Placement.Copy) },
                    onCut = { viewModel.putOnClipboard(Placement.Move) },
                    onRename = { renaming = File(state.selection.first()) },
                    onShare = { shareFiles(context, viewModel.selectedFiles()) },
                    onDelete = { deleting = viewModel.selectedFiles() },
                    canShare = state.selection.none { File(it).isDirectory },
                    onClose = viewModel::clearSelection,
                )
            } else {
                state.clipboard?.let {
                    PasteBar(it, onPaste = viewModel::paste, onClose = viewModel::clearClipboard)
                }
            }
            PathBar(state, hovered, targets, viewModel::openFolder)
        }

        drag?.let { DragBadge(it) }
    }

    looking?.let { path ->
        QuickLook(
            file = File(path),
            onEdit = {
                looking = null
                onEditText(File(path))
            },
            onOpenWith = { chooseApp(context, File(path)) },
            onDismiss = { looking = null },
        )
    }
    if (isNaming) {
        NameDialog(
            title = R.string.action_new_folder,
            initial = "",
            onDone = { isNaming = false; viewModel.createFolder(it) },
            onDismiss = { isNaming = false },
        )
    }
    renaming?.let { file ->
        NameDialog(
            title = R.string.action_rename,
            initial = file.name,
            onDone = { renaming = null; viewModel.rename(file, it) },
            onDismiss = { renaming = null },
        )
    }
    deleting?.let { files ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.files_delete_title)) },
            text = { Text(stringResource(R.string.files_delete_body, files.size)) },
            confirmButton = {
                TextButton(onClick = { deleting = null; viewModel.delete(files) }) {
                    Text(
                        stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
    // Asked rather than assumed: with no Option key to hold, a guess between copy and move
    // would be wrong half the time.
    drop?.let { current ->
        AlertDialog(
            onDismissRequest = { drop = null },
            title = {
                Text(
                    stringResource(
                        R.string.files_drop_title,
                        state.places.firstOrNull { it.file == current.folder }?.title()
                            ?: current.folder.name,
                    )
                )
            },
            text = { Text(stringResource(R.string.files_drop_body, current.files.size)) },
            confirmButton = {
                Row {
                    TextButton(
                        onClick = {
                            drop = null
                            viewModel.place(current.files, current.folder, Placement.Copy)
                        }
                    ) { Text(stringResource(R.string.action_copy)) }
                    TextButton(
                        onClick = {
                            drop = null
                            viewModel.place(current.files, current.folder, Placement.Move)
                        }
                    ) { Text(stringResource(R.string.action_move)) }
                }
            },
            dismissButton = {
                TextButton(onClick = { drop = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

private fun itemKey(item: FileItem) = "item:${item.path}"

/** A file stands for the folder it is in, so dropping between rows does the expected thing. */
private fun Modifier.itemTarget(item: FileItem, targets: MutableMap<String, Target>) =
    onGloballyPositioned {
        val folder = if (item.isFolder) item.file else item.file.parentFile ?: item.file
        targets[itemKey(item)] = Target(it.boundsInRoot(), folder, item)
    }

private fun Modifier.folderTarget(key: String, folder: File, targets: MutableMap<String, Target>) =
    onGloballyPositioned { targets[key] = Target(it.boundsInRoot(), folder, null) }

@Composable
private fun ForgetTarget(key: String, targets: MutableMap<String, Target>) {
    DisposableEffect(key) { onDispose { targets.remove(key) } }
}

/** The screen handles touch itself, so a screen reader has to be told what a row can do. */
private fun Modifier.itemSemantics(
    isSelected: Boolean,
    onOpen: () -> Unit,
    onSelect: () -> Unit,
) = semantics(mergeDescendants = true) {
    selected = isSelected
    onClick { onOpen(); true }
    onLongClick { onSelect(); true }
}

@Composable
private fun TitleBar(
    state: FilesState,
    title: String,
    onUp: () -> Unit,
    onView: (FilesView) -> Unit,
    onSort: (SortBy) -> Unit,
    onHidden: () -> Unit,
    onNewFolder: () -> Unit,
    onSelectAll: () -> Unit,
) {
    var isMenuOpen by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onUp, enabled = state.folder != state.root) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                stringResource(R.string.action_back),
            )
        }
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
            modifier = Modifier.weight(1f),
        )
        Row(
            Modifier
                .clip(RoundedCornerShape(9.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(2.dp),
        ) {
            ViewButton(
                R.drawable.ic_list_view, R.string.view_list, state.view == FilesView.List,
            ) { onView(FilesView.List) }
            ViewButton(
                R.drawable.ic_grid_view, R.string.view_grid, state.view == FilesView.Grid,
            ) { onView(FilesView.Grid) }
        }
        Box {
            IconButton(onClick = { isMenuOpen = true }) {
                Icon(Icons.Default.MoreVert, stringResource(R.string.action_more))
            }
            DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
                MenuLine(R.string.action_new_folder) { isMenuOpen = false; onNewFolder() }
                MenuLine(R.string.action_select_files) { isMenuOpen = false; onSelectAll() }
                HorizontalDivider()
                SortBy.entries.forEach { sort ->
                    MenuLine(sort.label(), isChecked = state.sortBy == sort) {
                        isMenuOpen = false
                        onSort(sort)
                    }
                }
                HorizontalDivider()
                MenuLine(R.string.show_hidden, isChecked = state.showHidden) {
                    isMenuOpen = false
                    onHidden()
                }
            }
        }
    }
}

@Composable
private fun ViewButton(icon: Int, label: Int, isSelected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(width = 42.dp, height = 34.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(
                if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent
            )
            .clickable(onClick = onClick)
            .semantics { selected = isSelected },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), stringResource(label), modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun MenuLine(label: Int, isChecked: Boolean = false, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        trailingIcon = if (isChecked) {
            { Icon(Icons.Default.Check, null) }
        } else {
            null
        },
        onClick = onClick,
    )
}

private fun SortBy.label(): Int = when (this) {
    SortBy.Name -> R.string.sort_name
    SortBy.Date -> R.string.sort_date
    SortBy.Size -> R.string.sort_size
    SortBy.Kind -> R.string.sort_kind
}

@Composable
private fun Place.title(): String = when (label) {
    PlaceLabel.Storage -> stringResource(R.string.place_storage)
    PlaceLabel.Downloads -> stringResource(R.string.place_downloads)
    PlaceLabel.Documents -> stringResource(R.string.place_documents)
    PlaceLabel.Pictures -> stringResource(R.string.place_pictures)
    PlaceLabel.Camera -> stringResource(R.string.place_camera)
    PlaceLabel.Movies -> stringResource(R.string.place_movies)
    PlaceLabel.Music -> stringResource(R.string.place_music)
    null -> file.name
}

/** Finder's sidebar laid on its side, where a phone has room for it. */
@Composable
private fun PlaceStrip(
    places: List<Place>,
    folder: File,
    hovered: File?,
    targets: MutableMap<String, Target>,
    onOpen: (File) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        places.forEach { place ->
            val key = "place:${place.file.path}"
            val isActive = place.file == folder || place.file == hovered
            Text(
                place.title(),
                style = MaterialTheme.typography.labelLarge,
                color = if (isActive) Color.White else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .folderTarget(key, place.file, targets)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (isActive) FinderBlue else MaterialTheme.colorScheme.surfaceVariant
                    )
                    .clickable { onOpen(place.file) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
            ForgetTarget(key, targets)
        }
    }
}

@Composable
private fun ListRow(
    row: OutlineRow,
    usage: Usage?,
    isStriped: Boolean,
    isExpanded: Boolean,
    isSelected: Boolean,
    isHovered: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier,
) {
    val item = row.item
    val isLit = isSelected || isHovered
    val muted = if (isLit) Color.White.copy(alpha = 0.85f) else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(
                when {
                    isLit -> FinderBlue
                    isStriped -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    else -> Color.Transparent
                }
            )
            .height(54.dp)
            .padding(start = 18.dp * row.depth.coerceAtMost(MAX_INDENT), end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (item.isFolder) {
            Box(
                Modifier.size(width = 34.dp, height = 48.dp).clickable(onClick = onToggle),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (isExpanded) {
                        Icons.Default.KeyboardArrowDown
                    } else {
                        Icons.AutoMirrored.Filled.KeyboardArrowRight
                    },
                    stringResource(
                        if (isExpanded) R.string.action_collapse else R.string.action_expand
                    ),
                    tint = muted,
                    modifier = Modifier.size(20.dp),
                )
            }
        } else {
            Box(Modifier.size(width = 34.dp, height = 48.dp))
        }
        FileIcon(item, 32.dp)
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(
                item.name,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isLit) Color.White else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                // The middle goes, not the end: the end is where the extension is.
                overflow = TextOverflow.MiddleEllipsis,
            )
            Text(
                modifiedDate(item),
                style = MaterialTheme.typography.labelSmall,
                color = muted,
                maxLines = 1,
            )
        }
        Extent(item, usage, isLit, Alignment.End)
    }
}

@Composable
private fun GridCell(
    item: FileItem,
    usage: Usage?,
    isSelected: Boolean,
    isHovered: Boolean,
    modifier: Modifier,
) {
    val isLit = isSelected || isHovered
    Column(
        modifier.fillMaxWidth().padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (isLit) FinderBlue.copy(alpha = 0.22f) else Color.Transparent
                )
                .padding(8.dp),
        ) { FileIcon(item, 68.dp) }
        Text(
            item.name,
            style = MaterialTheme.typography.labelMedium,
            color = if (isLit) Color.White else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(top = 3.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(if (isLit) FinderBlue else Color.Transparent)
                .padding(horizontal = 5.dp, vertical = 1.dp),
        )
        Extent(item, usage, isLit = false, Alignment.CenterHorizontally)
    }
}

/** How big something is: bytes for a file; for a folder its count, size and share of the whole. */
@Composable
private fun Extent(
    item: FileItem,
    usage: Usage?,
    isLit: Boolean,
    alignment: Alignment.Horizontal,
) {
    val context = LocalContext.current
    val color = if (isLit) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
    if (item.isEmpty) {
        Text(
            stringResource(R.string.files_empty_tag),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (isLit) Color.White else EmptyOrange,
            modifier = Modifier
                .background(EmptyOrange.copy(alpha = 0.14f), RoundedCornerShape(50))
                .padding(horizontal = 8.dp, vertical = 2.dp),
        )
        return
    }
    Column(horizontalAlignment = alignment) {
        val count = if (item.isFolder) stringResource(R.string.files_items, item.childCount) else {
            Formatter.formatShortFileSize(context, item.size)
        }
        Text(count, style = MaterialTheme.typography.labelSmall, color = color)
        if (usage != null) {
            Text(
                Formatter.formatShortFileSize(context, usage.bytes),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = color,
            )
            Box(
                Modifier
                    .padding(top = 2.dp)
                    .size(width = 64.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color.copy(alpha = 0.2f)),
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(usage.share)
                        .background(if (isLit) Color.White else FinderBlue)
                )
            }
        }
    }
}

@Composable
private fun modifiedDate(item: FileItem): String {
    val context = LocalContext.current
    return remember(item) {
        DateUtils.formatDateTime(
            context,
            item.modified,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or
                DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_TIME,
        )
    }
}

/** Most folders open at once, and a spinner that flashes by looks worse than none. */
@Composable
private fun SlowLoading() {
    var isSlow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(SPINNER_DELAY_MS)
        isSlow = true
    }
    if (isSlow) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    }
}

@Composable
private fun Notice(text: Int) {
    Box(Modifier.fillMaxSize().padding(40.dp), contentAlignment = Alignment.Center) {
        Text(
            stringResource(text),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ProgressBar(progress: Float, onCancel: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.files_working),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(end = 12.dp),
        )
        LinearProgressIndicator(
            progress = { progress },
            color = FinderBlue,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onCancel) {
            Icon(Icons.Default.Close, stringResource(R.string.action_cancel))
        }
    }
}

@Composable
private fun SelectionActions(
    count: Int,
    canShare: Boolean,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    ActionStrip(stringResource(R.string.files_selected, count), onClose) {
        IconButton(onClick = onCopy) {
            Icon(painterResource(R.drawable.ic_copy), stringResource(R.string.action_copy))
        }
        IconButton(onClick = onCut) {
            Icon(painterResource(R.drawable.ic_cut), stringResource(R.string.action_cut))
        }
        if (count == 1) {
            IconButton(onClick = onRename) {
                Icon(Icons.Default.Edit, stringResource(R.string.action_rename))
            }
        }
        if (canShare) {
            IconButton(onClick = onShare) {
                Icon(painterResource(R.drawable.ic_share), stringResource(R.string.action_share))
            }
        }
        IconButton(onClick = onDelete) {
            Icon(
                painterResource(R.drawable.ic_delete),
                stringResource(R.string.action_delete),
                tint = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun PasteBar(clipboard: FileClipboard, onPaste: () -> Unit, onClose: () -> Unit) {
    val label = when (clipboard.placement) {
        Placement.Copy -> R.string.files_ready_copy
        Placement.Move -> R.string.files_ready_move
    }
    ActionStrip(stringResource(label, clipboard.files.size), onClose) {
        TextButton(onClick = onPaste) {
            Icon(painterResource(R.drawable.ic_paste), null, tint = FinderBlue)
            Text(
                stringResource(R.string.action_paste),
                color = FinderBlue,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}

@Composable
private fun ActionStrip(label: String, onClose: () -> Unit, actions: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, stringResource(R.string.action_cancel))
            }
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            actions()
        }
    }
}

/** Where you are, and the way to drop something further up than the folder on screen. */
@Composable
private fun PathBar(
    state: FilesState,
    hovered: File?,
    targets: MutableMap<String, Target>,
    onOpen: (File) -> Unit,
) {
    val steps = remember(state.folder, state.root) {
        generateSequence(state.folder) { if (it == state.root) null else it.parentFile }
            .toList()
            .reversed()
    }
    val scroll = rememberScrollState()
    LaunchedEffect(steps, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        steps.forEachIndexed { index, step ->
            val key = "path:${step.path}"
            if (index > 0) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(14.dp),
                )
            }
            Row(
                Modifier
                    .folderTarget(key, step, targets)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (step == hovered) FinderBlue else Color.Transparent)
                    .clickable { onOpen(step) }
                    .padding(horizontal = 6.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FolderIcon(16.dp)
                Text(
                    state.places.firstOrNull { it.file == step }?.title() ?: step.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (step == hovered) Color.White else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            ForgetTarget(key, targets)
        }
    }
}

/** What is being carried, held above the finger so the finger does not hide it. */
@Composable
private fun DragBadge(drag: Drag) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.boundsInRoot().topLeft }) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 10.dp,
            modifier = Modifier.offset {
                val at = drag.at - origin
                IntOffset(at.x.toInt() - 40.dp.roundToPx(), at.y.toInt() - 72.dp.roundToPx())
            },
        ) {
            Row(
                Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val first = drag.files.first()
                FileIcon(remember(first) { FileItem.of(first) }, 28.dp)
                Text(
                    if (drag.files.size == 1) first.name.take(24) else "${drag.files.size}",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun NameDialog(
    title: Int,
    initial: String,
    onDone: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.files_name_hint)) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onDone(name) }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun AccessPrompt(onAnswered: () -> Unit) {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { answers ->
        // Once refused for good the system stops asking, and Settings is the only way back.
        if (answers.values.any { !it }) openAccessSettings(context)
        onAnswered()
    }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        FolderIcon(96.dp)
        Text(
            stringResource(R.string.files_access_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            stringResource(R.string.files_access_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 16.dp),
        )
        Button(
            onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    openAccessSettings(context)
                } else {
                    permission.launch(
                        arrayOf(
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE,
                        )
                    )
                }
            },
        ) { Text(stringResource(R.string.files_access_allow)) }
    }
}

private fun openAccessSettings(context: Context) {
    val app = "package:${context.packageName}".toUri()
    val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
        runCatching { context.startActivity(details) }
        return
    }
    // Some vendors ship without the per-app page, which leaves the general one.
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, app)
        )
    }.recoverCatching { context.startActivity(details) }
}

/** False when no installed app takes this kind of file. */
private fun openElsewhere(context: Context, file: File): Boolean = runCatching {
    context.startActivity(
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(Storage.uriFor(context, file), Storage.mimeType(file))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    )
}.isSuccess

/** Always asks, even where a default app is set: choosing is the point of the button. */
private fun chooseApp(context: Context, file: File) {
    val view = Intent(Intent.ACTION_VIEW)
        .setDataAndType(Storage.uriFor(context, file), Storage.mimeType(file))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching {
        context.startActivity(
            Intent.createChooser(view, context.getString(R.string.action_open_with))
        )
    }
}

private fun shareFiles(context: Context, files: List<File>) {
    val uris = ArrayList(files.map { Storage.uriFor(context, it) })
    val types = files.map { Storage.mimeType(it) }.distinct()
    val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = types.singleOrNull() ?: "*/*"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    if (uris.size == 1) {
        // Many apps only listen for the single form.
        intent.action = Intent.ACTION_SEND
        intent.removeExtra(Intent.EXTRA_STREAM)
        intent.putExtra(Intent.EXTRA_STREAM, uris.first())
    }
    runCatching {
        context.startActivity(
            Intent.createChooser(intent, context.getString(R.string.action_share))
        )
    }
}

private val FinderBlue = Color(0xFF0A64D8)

/** Past this the names would be squeezed out of a phone-width row. */
private const val MAX_INDENT = 6
private const val SPRING_OPEN_MS = 900L
private const val SCROLL_STEP_PX = 14f
private const val SPINNER_DELAY_MS = 300L
