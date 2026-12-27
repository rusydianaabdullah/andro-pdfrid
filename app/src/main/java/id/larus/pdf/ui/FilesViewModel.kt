package id.larus.pdf.ui

import android.app.Application
import android.content.Context
import android.media.MediaScannerConnection
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.larus.pdf.R
import id.larus.pdf.annot.AnnotationStore
import id.larus.pdf.data.Recents
import id.larus.pdf.files.FileItem
import id.larus.pdf.files.FileOps
import id.larus.pdf.files.FilesView
import id.larus.pdf.files.Listing
import id.larus.pdf.files.Outline
import id.larus.pdf.files.Place
import id.larus.pdf.files.PlaceLabel
import id.larus.pdf.files.Placement
import id.larus.pdf.files.SortBy
import id.larus.pdf.files.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class FileClipboard(val files: List<File>, val placement: Placement)

data class FilesState(
    val hasAccess: Boolean,
    /** Never empty: until the rest are found, the top folder would show as its path's "0". */
    val places: List<Place> = listOf(Place(Storage.primary, PlaceLabel.Storage)),
    val folder: File = Storage.primary,
    val listings: Map<String, Listing> = emptyMap(),
    /** Bytes inside each folder, filled in as they are counted. */
    val folderSizes: Map<String, Long> = emptyMap(),
    val expanded: Set<String> = emptySet(),
    val selection: Set<String> = emptySet(),
    val clipboard: FileClipboard? = null,
    val view: FilesView = FilesView.List,
    val sortBy: SortBy = SortBy.Name,
    val showHidden: Boolean = false,
    /** How far a copy, move or delete has got, from 0 to 1; null when nothing is running. */
    val progress: Float? = null,
    /** A string resource to show once. */
    val message: Int? = null,
) {
    val root: File get() = Storage.rootOf(folder, places)
}

/** Browsing, and every change made to files. One operation runs at a time. */
class FilesViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("files", Context.MODE_PRIVATE)
    private var operation: Job? = null
    private var measuring: Job? = null
    private val measuredAt = mutableMapOf<String, Long>()

    private val _state = MutableStateFlow(
        FilesState(
            hasAccess = Storage.hasAccess(application),
            view = saved(KEY_VIEW, FilesView.List),
            sortBy = saved(KEY_SORT, SortBy.Name),
            showHidden = prefs.getBoolean(KEY_HIDDEN, false),
        )
    )
    val state: StateFlow<FilesState> = _state.asStateFlow()

    /** Called on every return to the screen: access and files both change behind our back. */
    fun refresh() {
        val context = getApplication<Application>()
        val hasAccess = Storage.hasAccess(context)
        _state.update { it.copy(hasAccess = hasAccess) }
        if (!hasAccess) return
        viewModelScope.launch {
            reload()
            measureFolders()
        }
    }

    private suspend fun reload() = withContext(Dispatchers.IO) {
        val places = Storage.places(getApplication())
        val before = _state.value
        // The folder being shown may have been deleted, or its card pulled out.
        val folder = generateSequence(before.folder) { it.parentFile }
            .firstOrNull { it.isDirectory && it.canRead() } ?: Storage.primary
        val listings = (before.expanded + folder.path).associateWith { list(File(it)) }
        _state.update { now ->
            if (now.folder != before.folder) return@update now.copy(places = places)
            now.copy(
                places = places,
                folder = folder,
                listings = now.listings + listings,
                selection = now.selection.filterTo(mutableSetOf()) { File(it).exists() },
            )
        }
    }

    private fun list(folder: File): Listing {
        val files = folder.listFiles() ?: return Listing(emptyList(), readable = false)
        return Listing(files.map(FileItem::of))
    }

    fun openFolder(folder: File) {
        _state.update {
            it.copy(folder = folder, selection = emptySet(), expanded = emptySet())
        }
        load(folder)
    }

    /** False at the top of a volume, where Back should leave the app instead. */
    fun goUp(): Boolean {
        val current = _state.value
        val parent = current.folder.parentFile
        if (current.folder == current.root || parent == null) return false
        openFolder(parent)
        return true
    }

    fun toggleExpanded(folder: File) {
        val isOpening = folder.path !in _state.value.expanded
        _state.update {
            if (isOpening) {
                it.copy(expanded = it.expanded + folder.path)
            } else {
                // What a closed folder hides must not stay selected, or Delete would take
                // things that are no longer on screen.
                it.copy(
                    expanded = it.expanded - folder.path,
                    selection = it.selection.filterTo(mutableSetOf()) { path ->
                        path == folder.path || !File(path).startsWith(folder)
                    },
                )
            }
        }
        if (isOpening) load(folder)
    }

    private fun load(folder: File) {
        viewModelScope.launch {
            val listing = withContext(Dispatchers.IO) { list(folder) }
            _state.update { it.copy(listings = it.listings + (folder.path to listing)) }
            if (folder == _state.value.folder) measureFolders()
        }
    }

    /**
     * Sizes the folders directly inside the one on screen, and only those: each answer means
     * walking everything beneath it, which is too much to repeat for every opened branch.
     */
    private fun measureFolders() {
        measuring?.cancel()
        val folders = _state.value.run { listings[folder.path] }?.items.orEmpty()
            .filter { it.isFolder }
        measuring = viewModelScope.launch {
            folders.forEach { item ->
                val age = System.currentTimeMillis() - (measuredAt[item.path] ?: 0)
                if (age < SIZE_FRESH_MS) return@forEach
                val size = withContext(Dispatchers.IO) { FileOps.folderSize(item.file) }
                measuredAt[item.path] = System.currentTimeMillis()
                _state.update { it.copy(folderSizes = it.folderSizes + (item.path to size)) }
            }
        }
    }

    fun setView(view: FilesView) {
        prefs.edit { putString(KEY_VIEW, view.name) }
        // The grid shows one folder at a time, so nothing nested can stay selected in it.
        _state.update { it.copy(view = view, expanded = emptySet(), selection = emptySet()) }
    }

    fun setSort(sortBy: SortBy) {
        prefs.edit { putString(KEY_SORT, sortBy.name) }
        _state.update { it.copy(sortBy = sortBy) }
    }

    fun toggleHidden() {
        val showHidden = !_state.value.showHidden
        prefs.edit { putBoolean(KEY_HIDDEN, showHidden) }
        _state.update { it.copy(showHidden = showHidden, selection = emptySet()) }
    }

    fun toggleSelected(path: String) = _state.update {
        it.copy(selection = if (path in it.selection) it.selection - path else it.selection + path)
    }

    fun select(path: String) = _state.update { it.copy(selection = it.selection + path) }

    fun selectAll(paths: List<String>) = _state.update { it.copy(selection = paths.toSet()) }

    fun clearSelection() = _state.update { it.copy(selection = emptySet()) }

    fun selectedFiles(): List<File> = Outline.topLevel(_state.value.selection.map(::File))

    fun putOnClipboard(placement: Placement) {
        val files = selectedFiles()
        if (files.isEmpty()) return
        _state.update {
            it.copy(clipboard = FileClipboard(files, placement), selection = emptySet())
        }
    }

    fun clearClipboard() = _state.update { it.copy(clipboard = null) }

    fun paste() {
        val current = _state.value
        val clipboard = current.clipboard ?: return
        place(clipboard.files, current.folder, clipboard.placement)
    }

    fun place(files: List<File>, target: File, placement: Placement) = launchOperation {
        val total = FileOps.totalBytes(files).coerceAtLeast(1)
        if (placement == Placement.Copy && total > target.usableSpace) {
            return@launchOperation R.string.files_no_space
        }
        // Cut files can be pasted once; after that they are not where the clipboard says.
        // Copied ones can go on being pasted.
        if (placement == Placement.Move) _state.update { it.copy(clipboard = null) }
        var done = 0L
        var failures = 0
        files.forEach { source ->
            val placed = FileOps.place(source, target, placement) { bytes ->
                done += bytes
                _state.update { it.copy(progress = (done.toFloat() / total).coerceAtMost(1f)) }
            }
            when {
                placed == null -> failures++
                placed != source -> settle(source, placed, placement)
            }
        }
        if (failures > 0) R.string.files_some_failed else null
    }

    fun delete(files: List<File>) = launchOperation {
        var failures = 0
        files.forEachIndexed { index, file ->
            val inside = file.walkTopDown().filter { it.isFile }.toList()
            if (!FileOps.deleteTree(file)) failures++
            val gone = inside.filterNot { it.exists() }
            gone.filter(::isPdf).forEach { forget(it) }
            scan(gone)
            _state.update { it.copy(progress = (index + 1f) / files.size) }
        }
        if (failures > 0) R.string.files_some_failed else null
    }

    fun rename(file: File, name: String) = launchOperation {
        val renamed = FileOps.rename(file, name) ?: return@launchOperation R.string.files_bad_name
        if (renamed != file) settle(file, renamed, Placement.Move)
        null
    }

    fun createFolder(name: String) = launchOperation {
        val clean = name.trim()
        val folder = File(_state.value.folder, clean)
        val isValid = clean.isNotEmpty() && '/' !in clean && clean != "." && clean != ".."
        if (isValid && !folder.exists() && folder.mkdir()) null else R.string.files_bad_name
    }

    fun cancelOperation() {
        operation?.cancel()
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    fun show(message: Int) = _state.update { it.copy(message = message) }

    private fun launchOperation(work: suspend () -> Int?) {
        if (operation?.isActive == true) {
            show(R.string.files_busy)
            return
        }
        _state.update { it.copy(progress = 0f) }
        operation = viewModelScope.launch {
            var message: Int? = null
            try {
                message = withContext(Dispatchers.IO) { work() }
            } finally {
                // Cancelled or not, the disk has changed and the screen has to say so.
                withContext(NonCancellable) {
                    reload()
                    measuredAt.clear()
                    measureFolders()
                    // Last, and released with it: while the bar shows, a second operation is
                    // refused, so it must not vanish before one would be accepted.
                    operation = null
                    _state.update {
                        it.copy(progress = null, message = message, selection = emptySet())
                    }
                }
            }
        }
    }

    /**
     * Marks and reading position are filed under a document's address, so a moved PDF would
     * open blank and at page one unless they move with it.
     */
    private fun settle(source: File, placed: File, placement: Placement) {
        val context = getApplication<Application>()
        val arrived = placed.walkTopDown().filter { it.isFile }.toList()
        if (placement == Placement.Copy) {
            scan(arrived)
            return
        }
        val origins = arrived.map { if (it == placed) source else source.resolve(it.relativeTo(placed)) }
        arrived.zip(origins).filter { (file, _) -> isPdf(file) }.forEach { (file, origin) ->
            val from = Storage.uriFor(context, origin)
            val to = Storage.uriFor(context, file)
            AnnotationStore.get(context).move(from, to)
            Recents.get(context).move(from, to, file.name)
        }
        scan(arrived + origins)
    }

    private fun forget(pdf: File) {
        val context = getApplication<Application>()
        val uri = Storage.uriFor(context, pdf)
        AnnotationStore.get(context).save(uri, emptyList())
        Recents.get(context).remove(uri.toString())
    }

    /** Gallery and music apps list files from an index that does not notice changes itself. */
    private fun scan(files: List<File>) {
        if (files.isEmpty()) return
        MediaScannerConnection.scanFile(
            getApplication(), files.map { it.path }.toTypedArray(), null, null,
        )
    }

    private fun isPdf(file: File) = file.extension.equals("pdf", ignoreCase = true)

    private inline fun <reified T : Enum<T>> saved(key: String, default: T): T =
        prefs.getString(key, null)
            ?.let { name -> enumValues<T>().firstOrNull { it.name == name } }
            ?: default

    private companion object {
        const val KEY_VIEW = "view"
        const val KEY_SORT = "sort"
        const val KEY_HIDDEN = "hidden"
        const val SIZE_FRESH_MS = 60_000L
    }
}
