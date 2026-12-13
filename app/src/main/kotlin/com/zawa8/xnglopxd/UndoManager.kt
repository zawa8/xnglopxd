package com.zawa8.xnglopxd

import androidx.compose.ui.text.input.TextFieldValue

/**
 * Snapshot-based undo/redo. Continuous typing (edits less than a second
 * apart) collapses into one undo step; programmatic edits (replace, line
 * operations, transliterate...) are always their own step.
 */
class UndoManager(private val limit: Int = 200) {
    private val undoStack = ArrayDeque<TextFieldValue>()
    private val redoStack = ArrayDeque<TextFieldValue>()
    private var lastRecordMs = 0L
    private var lastWasTyping = false

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun reset() {
        undoStack.clear()
        redoStack.clear()
        lastWasTyping = false
    }

    /** Call with the value as it was BEFORE the edit is applied. */
    fun record(before: TextFieldValue, nowMs: Long, typing: Boolean) {
        val merge = typing && lastWasTyping && undoStack.isNotEmpty() && nowMs - lastRecordMs < 1000
        lastRecordMs = nowMs
        lastWasTyping = typing
        redoStack.clear()
        if (!merge) {
            undoStack.addLast(before)
            if (undoStack.size > limit) undoStack.removeFirst()
        }
    }

    fun undo(current: TextFieldValue): TextFieldValue? {
        val previous = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(current)
        lastWasTyping = false
        return previous
    }

    fun redo(current: TextFieldValue): TextFieldValue? {
        val next = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(current)
        lastWasTyping = false
        return next
    }
}
