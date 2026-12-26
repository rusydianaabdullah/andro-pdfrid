package id.larus.pdf.ui

import android.app.Application
import android.media.MediaScannerConnection
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.larus.pdf.R
import id.larus.pdf.files.OpenedText
import id.larus.pdf.files.TextFiles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

sealed interface EditorState {
    data object Loading : EditorState
    data object Failed : EditorState
    data class Editing(
        val file: File,
        val field: TextFieldState,
        val opened: OpenedText,
    ) : EditorState {
        val isChanged: Boolean get() = !opened.text.contentEquals(this.field.text)
    }
}

/** The one text file being edited. Lives here so that turning the phone keeps the typing. */
class EditorViewModel(application: Application) : AndroidViewModel(application) {

    var state by mutableStateOf<EditorState>(EditorState.Loading)
        private set
    var isSaving by mutableStateOf(false)
        private set
    /** A string resource to show once. */
    var message by mutableStateOf<Int?>(null)
        private set

    private var requested: File? = null
    private var loading: Job? = null

    fun open(file: File) {
        if (requested == file) return
        requested = file
        state = EditorState.Loading
        loading = viewModelScope.launch {
            state = try {
                val (opened, draft) = withContext(Dispatchers.IO) {
                    TextFiles.read(file) to draftOf(file).takeIf { it.exists() }?.readText()
                }
                if (draft != null) message = R.string.editor_draft_restored
                val field = TextFieldState(draft ?: opened.text, TextRange.Zero)
                EditorState.Editing(file, field, opened)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                EditorState.Failed
            }
        }
    }

    fun save(onSaved: () -> Unit) {
        val current = state as? EditorState.Editing ?: return
        if (isSaving) return
        isSaving = true
        val text = current.field.text.toString()
        viewModelScope.launch {
            try {
                val (file, opened) = withContext(Dispatchers.IO) {
                    val file = TextFiles.save(current.file, text, current.opened)
                    draftOf(current.file).delete()
                    file to TextFiles.read(file)
                }
                state = current.copy(file = file, opened = opened)
                message = if (file == current.file) R.string.editor_saved else R.string.editor_saved_copy
                MediaScannerConnection.scanFile(getApplication(), arrayOf(file.path), null, null)
                onSaved()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = R.string.editor_save_failed
            } finally {
                isSaving = false
            }
        }
    }

    /** Lets go of the file, unsaved changes included. */
    fun close() {
        loading?.cancel()
        (state as? EditorState.Editing)?.let { draftOf(it.file).delete() }
        requested = null
        state = EditorState.Loading
    }

    /** Android may end the app any time it is out of sight, and typing must survive that. */
    fun keepDraft() {
        val current = state as? EditorState.Editing ?: return
        val draft = draftOf(current.file)
        runCatching {
            if (current.isChanged) {
                draft.parentFile?.mkdirs()
                draft.writeText(current.field.text.toString())
            } else {
                draft.delete()
            }
        }
    }

    fun messageShown() {
        message = null
    }

    private fun draftOf(file: File): File {
        val name = UUID.nameUUIDFromBytes(file.path.toByteArray()).toString()
        return File(getApplication<Application>().noBackupFilesDir, "drafts/$name")
    }
}
