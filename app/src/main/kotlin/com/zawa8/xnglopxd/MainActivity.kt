@file:OptIn(ExperimentalMaterial3Api::class)

package com.zawa8.xnglopxd

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import xnglo.XngloCore

/**
 * htr-xnglo notepad: a Notepad++-flavoured text editor with File / Edit /
 * Search menus (new, open, save, save as, undo/redo, cut/copy/paste, line
 * operations, find / replace with regex, go to line), an xNglo font picker
 * and xnglotr transliteration.
 */
class MainActivity : ComponentActivity() {
    private val incoming = mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        incoming.value = viewUri(intent)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    NotepadScreen(
                        incomingUri = incoming.value,
                        onIncomingConsumed = { incoming.value = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incoming.value = viewUri(intent)
    }

    // "Open with htr-xnglo notepad" from a file manager.
    private fun viewUri(i: Intent?): Uri? = i?.takeIf { it.action == Intent.ACTION_VIEW }?.data
}

// Font picker options come from LocalFonts.ALL (the xNglo .ttf files in
// assets/fonts/); the selection is persisted via FontManager.
private fun familyFor(context: Context, option: LocalFontOption): FontFamily =
    FontManager.loadTypeface(context, option)?.let { FontFamily(it) } ?: FontFamily.Default

/** A modified document waiting for the user's save / discard / cancel decision. */
private class Pending(val doc: EditorState, val onDone: () -> Unit)

private val MATCH_BG = Color(0xFFFFF59D)
private val CURRENT_MATCH_BG = Color(0xFFFFB74D)

/** Paints every find match (the current one stronger) without touching the text. */
private class HighlightTransformation(
    private val ranges: List<IntRange>,
    private val currentStart: Int
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val styled = buildAnnotatedString {
            append(text)
            for (r in ranges) {
                if (r.last < text.length) {
                    addStyle(
                        SpanStyle(background = if (r.first == currentStart) CURRENT_MATCH_BG else MATCH_BG),
                        r.first,
                        r.last + 1
                    )
                }
            }
        }
        return TransformedText(styled, OffsetMapping.Identity)
    }
}

@Composable
fun NotepadScreen(incomingUri: Uri? = null, onIncomingConsumed: () -> Unit = {}) {
    val context = LocalContext.current
    // tabs: one EditorState per open document
    val docs = remember { mutableStateListOf(EditorState(context, "new 1")) }
    var active by remember { mutableIntStateOf(0) }
    var newCounter by remember { mutableIntStateOf(2) }
    val state = docs[active.coerceIn(0, docs.lastIndex)]
    val prefs = remember { context.getSharedPreferences("xnglopxd_prefs", Context.MODE_PRIVATE) }
    var wordWrap by remember { mutableStateOf(prefs.getBoolean("word-wrap", true)) }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var selectedFont by remember { mutableStateOf(FontManager.getSelectedOption(context)) }

    // text area
    val scroll = rememberScrollState()
    val focusRequester = remember { FocusRequester() }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var viewportPx by remember { mutableIntStateOf(0) }
    var viewportWidthPx by remember { mutableIntStateOf(0) }
    val hScroll = rememberScrollState()
    var revealTick by remember { mutableIntStateOf(0) }
    var focusOnReveal by remember { mutableStateOf(false) }

    // find / replace
    var findOpen by remember { mutableStateOf(false) }
    var replaceMode by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var matchCase by remember { mutableStateOf(false) }
    var useRegex by remember { mutableStateOf(false) }

    // dialogs
    var gotoOpen by remember { mutableStateOf(false) }
    var gotoText by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<Pending?>(null) }
    var saveAsTarget by remember { mutableStateOf<EditorState?>(null) }

    val saveAsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        saveAsTarget?.onSaveAsResult(uri)
        saveAsTarget = null
    }
    SideEffect {
        docs.forEach { d ->
            d.launchSaveAs = { name ->
                saveAsTarget = d
                saveAsLauncher.launch(name)
            }
        }
    }

    fun resetScroll() {
        scope.launch { scroll.scrollTo(0) }
    }

    fun switchTo(i: Int) {
        active = i.coerceIn(0, docs.lastIndex)
        resetScroll()
    }

    fun newTab() {
        docs.add(EditorState(context, "new ${newCounter++}"))
        switchTo(docs.lastIndex)
    }

    fun openInTab(uri: Uri) {
        val existing = docs.indexOfFirst { it.fileUri == uri }
        if (existing >= 0) {
            switchTo(existing)
            return
        }
        // reuse the current tab when it is an untouched empty one
        if (state.fileUri == null && !state.dirty && state.text.text.isEmpty()) {
            if (state.loadUri(uri)) resetScroll()
            return
        }
        val d = EditorState(context, "new ${newCounter}")
        if (d.loadUri(uri)) {
            newCounter++
            docs.add(d)
            switchTo(docs.lastIndex)
        }
    }

    fun closeTab(doc: EditorState) {
        val idx = docs.indexOf(doc)
        if (idx < 0) return
        docs.removeAt(idx)
        if (docs.isEmpty()) {
            docs.add(EditorState(context, "new ${newCounter++}"))
            active = 0
        } else {
            if (idx < active) active--
            active = active.coerceIn(0, docs.lastIndex)
        }
        resetScroll()
    }

    // Closes [doc], asking about unsaved changes first.
    fun requestClose(doc: EditorState) {
        if (doc.dirty) {
            switchTo(docs.indexOf(doc))
            pending = Pending(doc) { closeTab(doc) }
        } else {
            closeTab(doc)
        }
    }

    // Quits once every modified tab has been saved or discarded.
    fun doExit() {
        val d = docs.firstOrNull { it.dirty }
        if (d == null) {
            (context as? Activity)?.finish()
        } else {
            switchTo(docs.indexOf(d))
            pending = Pending(d) { doExit() }
        }
    }

    val openLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (e: Exception) {
                // not every provider offers persistable grants; the session grant is enough
            }
            openInTab(uri)
        }
    }

    fun doOpen() = openLauncher.launch(arrayOf("*/*"))

    LaunchedEffect(incomingUri) {
        if (incomingUri != null) {
            openInTab(incomingUri)
            onIncomingConsumed()
        }
    }

    // ---- find / replace ------------------------------------------------

    val text = state.text.text
    val matches = remember(text, query, matchCase, useRegex, findOpen) {
        if (findOpen && query.isNotEmpty()) TextOps.findAll(text, query, matchCase, useRegex) else emptyList()
    }

    fun selectMatch(r: IntRange) {
        state.setSelection(r.first, r.last + 1)
        focusOnReveal = false
        revealTick++
    }

    fun findNext() {
        TextOps.nextMatch(matches, state.text.selection.max)?.let { selectMatch(it) }
    }

    fun findPrev() {
        TextOps.prevMatch(matches, state.text.selection.min)?.let { selectMatch(it) }
    }

    fun onQueryChange(q: String) {
        query = q
        // incremental search: jump to the first match at/after the cursor
        val m = TextOps.findAll(state.text.text, q, matchCase, useRegex)
        TextOps.nextMatch(m, state.text.selection.min)?.let { selectMatch(it) }
    }

    fun replaceOne() {
        val sel = state.text.selection
        val cur = matches.firstOrNull { it.first == sel.min && it.last + 1 == sel.max }
        if (cur == null) {
            findNext()
            return
        }
        val full = state.text.text
        val rep = TextOps.expandReplacement(full, cur, query, replacement, matchCase, useRegex)
        val newText = full.substring(0, cur.first) + rep + full.substring(cur.last + 1)
        val after = cur.first + rep.length
        state.applyEdit(TextOps.Edit(newText, after, after))
        val m2 = TextOps.findAll(newText, query, matchCase, useRegex)
        TextOps.nextMatch(m2, after)?.let { selectMatch(it) }
    }

    fun replaceAllMatches() {
        val (result, n) = TextOps.replaceAll(state.text.text, query, replacement, matchCase, useRegex)
        if (n > 0) {
            val pos = state.text.selection.min.coerceAtMost(result.length)
            state.applyEdit(TextOps.Edit(result, pos, pos))
        }
        Toast.makeText(context, "$n replaced", Toast.LENGTH_SHORT).show()
    }

    fun openFind(withReplace: Boolean) {
        findOpen = true
        replaceMode = withReplace
        val sel = state.selectedText()
        if (sel.isNotEmpty() && !sel.contains('\n') && sel.length < 200) query = sel
    }

    fun goTo() {
        val n = gotoText.toIntOrNull()
        if (n != null) {
            state.setSelection(TextOps.offsetOfLine(state.text.text, n))
            focusOnReveal = true
            revealTick++
        }
        gotoOpen = false
        gotoText = ""
    }

    LaunchedEffect(revealTick) {
        if (revealTick == 0) return@LaunchedEffect
        delay(80) // let the new text/layout settle
        val l = layout
        val off = state.text.selection.start
        if (l != null && off <= l.layoutInput.text.length) {
            val top = l.getCursorRect(off).top
            scroll.animateScrollTo((top - viewportPx / 3f).toInt().coerceAtLeast(0))
        }
        if (focusOnReveal) {
            try {
                focusRequester.requestFocus()
            } catch (e: Exception) {
                // text field not attached yet
            }
        }
    }

    BackHandler(enabled = findOpen || docs.any { it.dirty }) {
        if (findOpen) findOpen = false else doExit()
    }

    // ---- hardware keyboard shortcuts (Notepad++ style) ------------------

    fun handleKey(e: KeyEvent): Boolean {
        if (e.type != KeyEventType.KeyDown) return false
        if (e.key == Key.F3) {
            if (e.isShiftPressed) findPrev() else findNext()
            return true
        }
        if (!e.isCtrlPressed) return false
        return when (e.key) {
            Key.N -> { newTab(); true }
            Key.O -> { doOpen(); true }
            Key.W -> { requestClose(state); true }
            Key.Tab -> {
                val step = if (e.isShiftPressed) -1 else 1
                switchTo((docs.indexOf(state) + step + docs.size) % docs.size)
                true
            }
            Key.S -> { if (e.isShiftPressed) state.saveAs() else state.save(); true }
            Key.F -> { openFind(false); true }
            Key.H -> { openFind(true); true }
            Key.G -> { gotoOpen = true; true }
            Key.Z -> { if (e.isShiftPressed) state.redo() else state.undo(); true }
            Key.Y -> { state.redo(); true }
            Key.D -> { state.duplicateLine(); true }
            Key.L -> { state.deleteLine(); true }
            else -> false
        }
    }

    // ---- derived status-bar values --------------------------------------

    val lineCol = remember(text, state.text.selection.start) { TextOps.lineCol(text, state.text.selection.start) }
    val lineTotal = remember(text) { TextOps.lineCount(text) }

    val highlight: VisualTransformation = if (findOpen && matches.isNotEmpty()) {
        val sel = state.text.selection
        val currentStart = matches.firstOrNull { it.first == sel.min && it.last + 1 == sel.max }?.first ?: -1
        HighlightTransformation(matches.take(3000), currentStart)
    } else {
        VisualTransformation.None
    }

    Scaffold(
        modifier = Modifier.onPreviewKeyEvent { handleKey(it) },
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(
                            (if (state.dirty) "*" else "") + state.fileName,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    actions = {
                        IconButton(onClick = { state.save() }) {
                            Icon(Icons.Filled.Save, contentDescription = "Save")
                        }
                        IconButton(onClick = { state.undo() }) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                        }
                        IconButton(onClick = { state.redo() }) {
                            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                        }
                    }
                )
                // Notepad++-style menu bar
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    MenuButton("File") { close ->
                        MenuItem("New", "Ctrl+N") { close(); newTab() }
                        MenuItem("Open...", "Ctrl+O") { close(); doOpen() }
                        HorizontalDivider()
                        MenuItem("Save", "Ctrl+S") { close(); state.save() }
                        MenuItem("Save as...", "Ctrl+Shift+S") { close(); state.saveAs() }
                        HorizontalDivider()
                        MenuItem("Close tab", "Ctrl+W") { close(); requestClose(state) }
                        MenuItem("Exit") { close(); doExit() }
                    }
                    MenuButton("Edit") { close ->
                        MenuItem("Undo", "Ctrl+Z", enabled = state.undoManager.canUndo) { close(); state.undo() }
                        MenuItem("Redo", "Ctrl+Y", enabled = state.undoManager.canRedo) { close(); state.redo() }
                        HorizontalDivider()
                        MenuItem("Cut") { close(); clipboard.setText(AnnotatedString(state.cut())) }
                        MenuItem("Copy") { close(); clipboard.setText(AnnotatedString(state.selectionOrLine())) }
                        MenuItem("Paste") {
                            close()
                            clipboard.getText()?.text?.let {
                                state.replaceSelection(it.replace("\r\n", "\n").replace('\r', '\n'))
                            }
                        }
                        MenuItem("Select all", "Ctrl+A") { close(); state.selectAll() }
                        HorizontalDivider()
                        MenuItem("Duplicate line", "Ctrl+D") { close(); state.duplicateLine() }
                        MenuItem("Delete line", "Ctrl+L") { close(); state.deleteLine() }
                        MenuItem("Move line up") { close(); state.moveLineUp() }
                        MenuItem("Move line down") { close(); state.moveLineDown() }
                        HorizontalDivider()
                        MenuItem("UPPERCASE") { close(); state.transformSelection { it.uppercase() } }
                        MenuItem("lowercase") { close(); state.transformSelection { it.lowercase() } }
                        MenuItem("Trim trailing spaces") { close(); state.transformSelection(TextOps::trimTrailingSpaces) }
                        HorizontalDivider()
                        MenuItem("Insert date/time") {
                            close()
                            state.replaceSelection(
                                SimpleDateFormat("HH:mm dd-MM-yyyy", Locale.getDefault()).format(Date())
                            )
                        }
                    }
                    MenuButton("Search") { close ->
                        MenuItem("Find...", "Ctrl+F") { close(); openFind(false) }
                        MenuItem("Replace...", "Ctrl+H") { close(); openFind(true) }
                        MenuItem("Find next", "F3", enabled = matches.isNotEmpty()) { close(); findNext() }
                        MenuItem("Find previous", "Shift+F3", enabled = matches.isNotEmpty()) { close(); findPrev() }
                        HorizontalDivider()
                        MenuItem("Go to line...", "Ctrl+G") { close(); gotoOpen = true }
                    }
                    MenuButton("View") { close ->
                        MenuItem(if (wordWrap) "Word wrap: on" else "Word wrap: off") {
                            close()
                            wordWrap = !wordWrap
                            prefs.edit().putBoolean("word-wrap", wordWrap).apply()
                        }
                        MenuItem("Next tab", "Ctrl+Tab", enabled = docs.size > 1) {
                            close()
                            switchTo((docs.indexOf(state) + 1) % docs.size)
                        }
                        MenuItem("Previous tab", "Ctrl+Shift+Tab", enabled = docs.size > 1) {
                            close()
                            switchTo((docs.indexOf(state) - 1 + docs.size) % docs.size)
                        }
                    }
                    MenuButton("Font") { close ->
                        LocalFonts.ALL.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        option.displayName,
                                        fontFamily = familyFor(context, option),
                                        color = if (option.id == selectedFont.id)
                                            MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    selectedFont = option
                                    FontManager.setSelectedFontId(context, option.id)
                                    close()
                                }
                            )
                        }
                    }
                    MenuButton("Translit") { close ->
                        MenuItem("-> xi38 (full romanization)") {
                            close()
                            state.transformSelection(XngloCore::toXi38)
                        }
                        MenuItem("-> u38 (keep native letters)") {
                            close()
                            state.transformSelection(XngloCore::toU38)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val sel = active.coerceIn(0, docs.lastIndex)
                    ScrollableTabRow(
                        selectedTabIndex = sel,
                        edgePadding = 0.dp,
                        modifier = Modifier.weight(1f)
                    ) {
                        docs.forEachIndexed { i, d ->
                            Tab(selected = i == sel, onClick = { switchTo(i) }) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        (if (d.dirty) "*" else "") + d.fileName,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 140.dp)
                                    )
                                    IconButton(onClick = { requestClose(d) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Filled.Close, contentDescription = "Close tab", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                    IconButton(onClick = { newTab() }) { Icon(Icons.Filled.Add, contentDescription = "New tab") }
                }
                HorizontalDivider()
            }
        },
        bottomBar = {
            Column {
                if (findOpen) {
                    FindBar(
                        query = query,
                        onQuery = { onQueryChange(it) },
                        replacement = replacement,
                        onReplacement = { replacement = it },
                        replaceMode = replaceMode,
                        onToggleReplace = { replaceMode = !replaceMode },
                        matchCase = matchCase,
                        onMatchCase = { matchCase = !matchCase },
                        useRegex = useRegex,
                        onRegex = { useRegex = !useRegex },
                        status = when {
                            query.isEmpty() -> ""
                            useRegex && !TextOps.isValidRegex(query) -> "invalid regex"
                            else -> "${matches.size} matches"
                        },
                        onPrev = { findPrev() },
                        onNext = { findNext() },
                        onReplaceOne = { replaceOne() },
                        onReplaceAll = { replaceAllMatches() },
                        onClose = { findOpen = false }
                    )
                }
                StatusBar(
                    line = lineCol.line,
                    col = lineCol.col,
                    selectedChars = state.text.selection.length,
                    length = text.length,
                    lines = lineTotal,
                    eol = state.eol,
                    onToggleEol = { state.toggleEol() }
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .onSizeChanged {
                    viewportPx = it.height
                    viewportWidthPx = it.width
                }
        ) {
            val density = LocalDensity.current
            val minHeight = (with(density) { viewportPx.toDp() } - 24.dp).coerceAtLeast(0.dp)
            val minWidth = (with(density) { viewportWidthPx.toDp() } - 24.dp).coerceAtLeast(0.dp)
            val field: @Composable (Modifier) -> Unit = { m ->
                BasicTextField(
                    value = state.text,
                    onValueChange = { state.onUserChange(it) },
                    modifier = m
                        .defaultMinSize(minHeight = minHeight)
                        .focusRequester(focusRequester),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontFamily = familyFor(context, selectedFont)
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    visualTransformation = highlight,
                    onTextLayout = { layout = it },
                    keyboardOptions = KeyboardOptions.Default
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { focusRequester.requestFocus() }
                    .padding(12.dp)
            ) {
                if (wordWrap) {
                    field(Modifier.fillMaxWidth())
                } else {
                    // unbounded width inside a horizontal scroll = no wrapping
                    Box(modifier = Modifier.horizontalScroll(hScroll)) {
                        field(Modifier.defaultMinSize(minWidth = minWidth))
                    }
                }
            }
        }
    }

    // ---- dialogs --------------------------------------------------------

    pending?.let { p ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Unsaved changes") },
            text = { Text("Save changes to ${p.doc.fileName}?") },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    p.doc.save(p.onDone)
                }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        pending = null
                        p.doc.discardChanges()
                        p.onDone()
                    }) { Text("Don't save") }
                    TextButton(onClick = { pending = null }) { Text("Cancel") }
                }
            }
        )
    }

    if (gotoOpen) {
        AlertDialog(
            onDismissRequest = { gotoOpen = false },
            title = { Text("Go to line") },
            text = {
                OutlinedTextField(
                    value = gotoText,
                    onValueChange = { gotoText = it.filter(Char::isDigit) },
                    singleLine = true,
                    label = { Text("Line (1 - $lineTotal)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { goTo() })
                )
            },
            confirmButton = { TextButton(onClick = { goTo() }) { Text("Go") } },
            dismissButton = { TextButton(onClick = { gotoOpen = false }) { Text("Cancel") } }
        )
    }
}

// ------------------------------------------------------------------ pieces

@Composable
private fun MenuButton(label: String, content: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val close: () -> Unit = { open = false }
    Box {
        TextButton(onClick = { open = true }) { Text(label) }
        DropdownMenu(expanded = open, onDismissRequest = close) {
            content(this, close)
        }
    }
}

@Composable
private fun MenuItem(
    label: String,
    shortcut: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    DropdownMenuItem(
        text = {
            Row(modifier = Modifier.widthIn(min = 220.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, modifier = Modifier.weight(1f))
                if (shortcut != null) {
                    Text(
                        shortcut,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        },
        enabled = enabled,
        onClick = onClick
    )
}

@Composable
private fun StatusBar(
    line: Int,
    col: Int,
    selectedChars: Int,
    length: Int,
    lines: Int,
    eol: String,
    onToggleEol: () -> Unit
) {
    Surface(tonalElevation = 3.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Ln $line, Col $col", style = MaterialTheme.typography.labelMedium)
            if (selectedChars > 0) Text("Sel $selectedChars", style = MaterialTheme.typography.labelMedium)
            Text("$length chars, $lines lines", style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.weight(1f))
            Text(
                if (eol == "\n") "LF" else "CRLF",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { onToggleEol() }
            )
            Text("UTF-8", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun FindBar(
    query: String,
    onQuery: (String) -> Unit,
    replacement: String,
    onReplacement: (String) -> Unit,
    replaceMode: Boolean,
    onToggleReplace: () -> Unit,
    matchCase: Boolean,
    onMatchCase: () -> Unit,
    useRegex: Boolean,
    onRegex: () -> Unit,
    status: String,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onReplaceOne: () -> Unit,
    onReplaceAll: () -> Unit,
    onClose: () -> Unit
) {
    Surface(tonalElevation = 6.dp) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    placeholder = { Text("Find") },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onNext() })
                )
                IconButton(onClick = onPrev) { Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Previous match") }
                IconButton(onClick = onNext) { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Next match") }
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close find") }
            }
            if (replaceMode) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = replacement,
                        onValueChange = onReplacement,
                        singleLine = true,
                        placeholder = { Text("Replace with") },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onReplaceOne) { Text("Replace") }
                    TextButton(onClick = onReplaceAll) { Text("All") }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = matchCase, onClick = onMatchCase, label = { Text("Aa") })
                FilterChip(selected = useRegex, onClick = onRegex, label = { Text(".*") })
                FilterChip(selected = replaceMode, onClick = onToggleReplace, label = { Text("Replace") })
                Text(status, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
