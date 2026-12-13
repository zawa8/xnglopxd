package com.zawa8.xnglopxd

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/**
 * Everything about the open document: text + selection, the file it came
 * from, modified flag, line-ending style, undo history, and the file / edit
 * operations the menus call.
 */
class EditorState(private val context: Context, private val untitledName: String = "untitled") {
    var text by mutableStateOf(TextFieldValue(""))
        private set
    var fileUri by mutableStateOf<Uri?>(null)
        private set
    var fileName by mutableStateOf(untitledName)
        private set
    var dirty by mutableStateOf(false)
        private set

    /** Line separator used when saving: "\n" (LF) or "\r\n" (CRLF). */
    var eol by mutableStateOf("\n")
        private set

    val undoManager = UndoManager()

    /** Set by the UI: opens the "save as" picker with a suggested file name. */
    var launchSaveAs: ((String) -> Unit)? = null

    // Runs once the pending save-as completes (e.g. "save, then open another file").
    private var afterSave: (() -> Unit)? = null

    private fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    // ------------------------------------------------------------- editing

    /** Called for every keystroke / IME change coming from the text field. */
    fun onUserChange(new: TextFieldValue) {
        if (new.text != text.text) {
            undoManager.record(text, System.currentTimeMillis(), typing = true)
            dirty = true
        }
        text = new
    }

    fun setSelection(start: Int, end: Int = start) {
        val n = text.text.length
        text = text.copy(selection = TextRange(start.coerceIn(0, n), end.coerceIn(0, n)))
    }

    fun applyEdit(e: TextOps.Edit) {
        undoManager.record(text, System.currentTimeMillis(), typing = false)
        text = TextFieldValue(e.text, TextRange(e.selStart.coerceIn(0, e.text.length), e.selEnd.coerceIn(0, e.text.length)))
        dirty = true
    }

    fun selectAll() = setSelection(0, text.text.length)

    fun selectedText(): String = text.text.substring(text.selection.min, text.selection.max)

    /** Selected text, or the current line when nothing is selected (like Notepad++ copy/cut). */
    fun selectionOrLine(): String =
        if (text.selection.collapsed) TextOps.currentLine(text.text, text.selection.start) else selectedText()

    fun replaceSelection(replacement: String) {
        val full = text.text
        val sel = text.selection
        val end = sel.min + replacement.length
        applyEdit(TextOps.Edit(full.substring(0, sel.min) + replacement + full.substring(sel.max), end, end))
    }

    fun cut(): String {
        val s = selectionOrLine()
        if (text.selection.collapsed) {
            val full = text.text
            val ls = TextOps.lineStart(full, text.selection.start)
            val le = TextOps.lineEnd(full, text.selection.start)
            val cutEnd = if (le < full.length) le + 1 else le
            applyEdit(TextOps.Edit(full.substring(0, ls) + full.substring(cutEnd), ls, ls))
        } else {
            replaceSelection("")
        }
        return s
    }

    /** Applies [transform] to the selection, or the whole document when nothing is selected. */
    fun transformSelection(transform: (String) -> String) {
        val sel = text.selection
        val full = text.text
        if (sel.collapsed) {
            val result = transform(full)
            applyEdit(TextOps.Edit(result, result.length, result.length))
        } else {
            val before = full.substring(0, sel.min)
            val result = transform(full.substring(sel.min, sel.max))
            val after = full.substring(sel.max)
            applyEdit(TextOps.Edit(before + result + after, before.length + result.length, before.length + result.length))
        }
    }

    fun duplicateLine() = applyEdit(TextOps.duplicateLine(text.text, text.selection.min, text.selection.max))
    fun deleteLine() = applyEdit(TextOps.deleteLine(text.text, text.selection.min, text.selection.max))
    fun moveLineUp() = TextOps.moveLineUp(text.text, text.selection.min, text.selection.max)?.let { applyEdit(it) }
    fun moveLineDown() = TextOps.moveLineDown(text.text, text.selection.min, text.selection.max)?.let { applyEdit(it) }

    fun undo() {
        undoManager.undo(text)?.let {
            text = it
            dirty = true
        }
    }

    fun redo() {
        undoManager.redo(text)?.let {
            text = it
            dirty = true
        }
    }

    fun toggleEol() {
        eol = if (eol == "\n") "\r\n" else "\n"
        dirty = true
    }

    // ---------------------------------------------------------------- files

    fun newDocument() {
        text = TextFieldValue("")
        fileUri = null
        fileName = untitledName
        eol = "\n"
        dirty = false
        undoManager.reset()
    }

    /** Marks the document as unmodified (used by "don't save"). */
    fun discardChanges() {
        dirty = false
    }

    fun loadUri(uri: Uri): Boolean {
        return try {
            var s = FileIo.readText(context, uri)
            if (s.startsWith("\uFEFF")) s = s.substring(1) // UTF-8 BOM
            val crlf = s.contains("\r\n")
            s = s.replace("\r\n", "\n").replace('\r', '\n')
            text = TextFieldValue(s, TextRange(0))
            fileUri = uri
            fileName = FileIo.displayName(context, uri)
            eol = if (crlf) "\r\n" else "\n"
            dirty = false
            undoManager.reset()
            true
        } catch (e: Exception) {
            toast("Open failed: ${e.message}")
            false
        }
    }

    private fun writeTo(uri: Uri): Boolean = try {
        val out = if (eol == "\n") text.text else text.text.replace("\n", eol)
        FileIo.writeText(context, uri, out)
        fileUri = uri
        fileName = FileIo.displayName(context, uri)
        dirty = false
        toast("Saved $fileName")
        true
    } catch (e: Exception) {
        toast("Save failed: ${e.message}")
        false
    }

    /** Save to the current file, or ask for a name if there is none (or it can't be written). */
    fun save(then: (() -> Unit)? = null) {
        val uri = fileUri
        if (uri != null && writeTo(uri)) {
            then?.invoke()
        } else {
            saveAs(then)
        }
    }

    fun saveAs(then: (() -> Unit)? = null) {
        afterSave = then
        launchSaveAs?.invoke(if (fileUri == null) "$fileName.txt" else fileName)
    }

    /** Result of the save-as picker (null = cancelled). */
    fun onSaveAsResult(uri: Uri?) {
        val then = afterSave
        afterSave = null
        if (uri != null && writeTo(uri)) then?.invoke()
    }
}
