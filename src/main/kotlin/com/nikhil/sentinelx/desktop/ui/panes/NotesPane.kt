package com.nikhil.sentinelx.desktop.ui.panes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.nikhil.sentinelx.desktop.core.format.*
import com.nikhil.sentinelx.desktop.ui.AppState
import com.nikhil.sentinelx.desktop.ui.PanelRequest
import com.nikhil.sentinelx.desktop.ui.Section
import com.nikhil.sentinelx.desktop.ui.components.*
import com.nikhil.sentinelx.desktop.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Sigil definitions, matching `sigilDefs` in the Android app. */
data class Sigil(val name: String, val color: Color, val glyph: String)

val sigils = listOf(
    Sigil("GENERAL", GoldTarnished, "ᚠ"),
    Sigil("SECRET", PurpleMystic, "ᛉ"),
    Sigil("BATTLE", ExpenseRed, "ᛏ"),
    Sigil("WISDOM", CyanGlow, "ᚱ"),
    Sigil("WEALTH", IncomeGreen, "ᚢ"),
    Sigil("WARNING", AmberWarn, "ᛜ")
)

fun sigilOf(name: String): Sigil = sigils.firstOrNull { it.name == name } ?: sigils[0]

/**
 * Per-note colours, hex-identical to `noteColorChoices` on the phone so a note keeps
 * its colour across a merge. The stored value is the hex, so anything the phone sends
 * renders here even if this list drifts.
 */
val noteColorChoices: List<String?> = listOf(
    null, "#B0413E", "#B07C3E", "#7A8C3E", "#3E8C6B",
    "#3E7A8C", "#4E5FA8", "#7B4E9E", "#9E4E7B"
)

/** Never throws — a hand-edited or foreign hex just falls back to no colour. */
fun parseNoteColor(hex: String?): Color? = hex?.trim()?.removePrefix("#")
    ?.takeIf { it.length == 6 }
    ?.let { runCatching { Color(0xFF000000L or it.toLong(16)) }.getOrNull() }

/** Thin checklist progress track, shared by the list row, the reader and the editor. */
@Composable
fun NoteProgressTrack(fraction: Float, accent: Color, height: androidx.compose.ui.unit.Dp = 3.dp) {
    Box(
        Modifier.fillMaxWidth().height(height)
            .clip(RoundedCornerShape(2.dp))
            .background(ObsidianInk)
            .border(1.dp, GoldTarnished.copy(0.08f), RoundedCornerShape(2.dp))
    ) {
        Box(
            Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(Brush.horizontalGradient(listOf(accent.copy(0.55f), accent)))
        )
    }
}

/** Black glass — every Obsidian Court surface in this pane starts from it. */
private val NoteGlass = Brush.linearGradient(listOf(ObsidianGlassTop, ObsidianGlassBottom))

/**
 * How many folder tiles run a molten edge at rest. Beyond this a tile lights only
 * under the pointer — motion has to stay meaningful, not a wall of sweeping light.
 */
private const val LIT_FOLDER_TILES = 4

private val dateFormat = SimpleDateFormat("d MMM yyyy", Locale.getDefault())
private val sortModes = listOf("RECENT", "TITLE", "SIGIL")

/** One folder as the pane sees it. The tree, the counts and the seals are worked out there. */
private typealias FolderRowData = FolderNode

@Composable
fun NotesPane(state: AppState) {
    var query by remember { mutableStateOf("") }
    var showArchive by remember { mutableStateOf(false) }
    var sortIndex by remember { mutableStateOf(0) }
    var openFolderKey by remember { mutableStateOf<String?>(null) }
    var selectMode by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf(setOf<Int>()) }
    var selectedId by remember { mutableStateOf<Int?>(null) }

    var passcodeAsk by remember { mutableStateOf<FolderRowData?>(null) }
    var curtainAsk by remember { mutableStateOf<FolderRowData?>(null) }
    var lockDialogFor by remember { mutableStateOf<FolderRowData?>(null) }
    var settingsFor by remember { mutableStateOf<FolderRowData?>(null) }
    var showNewFolder by remember { mutableStateOf(false) }
    var showMovePicker by remember { mutableStateOf(false) }
    var confirmBulkDelete by remember { mutableStateOf(false) }

    val notes = state.backup.prophecies
    val unlockedFolders = state.unlockedFolders

    val folders = remember(notes, state.backup.noteFolders, unlockedFolders) {
        FolderTree.build(state.backup.noteFolders, notes.filter { !it.isArchived }, unlockedFolders)
    }
    val sealedKeys = remember(state.backup.noteFolders, unlockedFolders) {
        FolderTree.closedKeys(state.backup.noteFolders, unlockedFolders)
    }
    val openFolder = folders.firstOrNull { it.key == openFolderKey && !it.sealed && !it.hidden }
    // The folders on show: those at the top, or those directly inside the open one.
    val shelf = folders.filter { it.parentKey == openFolder?.key }
    // A folder that vanished or re-sealed closes, back to the nearest open one around it.
    LaunchedEffect(folders.map { Triple(it.key, it.sealed, it.hidden) }) {
        val open = folders.filter { !it.sealed && !it.hidden }.map { it.key }.toSet()
        while (openFolderKey != null && openFolderKey !in open) openFolderKey = FolderTree.parent(openFolderKey)
    }
    LaunchedEffect(openFolderKey, showArchive) { selection = setOf() }

    fun sort(list: List<ProphecyEntity>): List<ProphecyEntity> {
        val base = when (sortModes[sortIndex]) {
            "TITLE" -> list.sortedBy { it.title.lowercase() }
            "SIGIL" -> list.sortedWith(compareBy({ it.sigil }, { -it.timestamp }))
            else -> list.sortedByDescending { it.timestamp }
        }
        // Pinned float to the top whatever the sort — that is what a pin is.
        return base.sortedByDescending { it.isPinned }
    }

    val searching = query.isNotBlank()
    val listed: List<ProphecyEntity> = remember(notes, sealedKeys, query, showArchive, openFolderKey, sortIndex) {
        val visible = notes.filter {
            it.isArchived == showArchive && FolderTree.gate(it.folder, sealedKeys) == null
        }
        sort(
            when {
                // A search in here reaches into the folders inside; browsing shows only its own.
                openFolder != null -> visible.filter {
                    (folderKey(it.folder) == openFolder.key ||
                        (searching && FolderTree.isInside(it.folder, openFolder.name))) && it.matchesQuery(query)
                }
                searching || showArchive -> visible.filter { it.matchesQuery(query) }
                // Home: pinned from anywhere unsealed, plus the unfiled notes.
                else -> visible.filter { it.isPinned || it.folderName() == null }
            }
        )
    }

    // Sealed folders whose hidden notes match the current search — surfaced as one
    // row each, so the seal hides the contents without lying about them.
    val sealedMatches = remember(folders, notes, query, showArchive, openFolderKey) {
        if (!searching && !showArchive) emptyList()
        else {
            // Counted against the outermost seal: a folder inside it is not even named.
            val hidden = notes.filter {
                it.isArchived == showArchive && it.matchesQuery(query) &&
                    (openFolder == null || FolderTree.isInside(it.folder, openFolder.name))
            }.mapNotNull { FolderTree.gate(it.folder, sealedKeys) }.groupingBy { it }.eachCount()
            folders.mapNotNull { view -> hidden[view.key]?.let { view to it } }
        }
    }

    val selected = listed.firstOrNull { it.id == selectedId }
        ?: listed.firstOrNull().also { selectedId = it?.id }

    fun unseal(view: FolderRowData, then: () -> Unit) {
        if (view.record?.hasPasscode() == true) passcodeAsk = view else curtainAsk = view
        // The dialogs call markFolderUnlocked and re-run this intent themselves.
        pendingUnseal = then
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            PaneHeader(
                "Notes",
                "${notes.count { !it.isArchived }} entries · ${folders.count { !it.hidden }} folders" +
                    (notes.count { it.isArchived }.takeIf { it > 0 }?.let { " · $it archived" } ?: "")
            ) { TransferActions(state, Section.NOTES) }

            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier.width(330.dp).fillMaxHeight()
                        .background(BackgroundVoid.copy(0.5f))
                        // Engraved edge between the rail and the reader.
                        .drawBehind {
                            drawLine(
                                GoldTarnished.copy(0.12f),
                                Offset(size.width - 0.5f, 0f), Offset(size.width - 0.5f, size.height), 1f
                            )
                        }
                        .padding(horizontal = 18.dp)
                ) {
                    SearchField(query, { query = it }, "Search notes, steps and folders")
                    Spacer(Modifier.height(8.dp))

                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        RailChip(
                            if (notes.any { it.isArchived }) "ARCHIVE" else "ARCHIVE",
                            showArchive, PurpleMystic
                        ) { showArchive = !showArchive; openFolderKey = null }
                        RailChip("SELECT", selectMode, CyanGlow) {
                            selectMode = !selectMode
                            if (!selectMode) selection = setOf()
                        }
                        Spacer(Modifier.weight(1f))
                        Box(
                            Modifier.clip(RoundedCornerShape(9.dp))
                                .background(NoteGlass)
                                .border(1.dp, GoldTarnished.copy(0.22f), RoundedCornerShape(9.dp))
                                .clickable { sortIndex = (sortIndex + 1) % sortModes.size }
                                .padding(horizontal = 11.dp, vertical = 6.dp)
                        ) {
                            Text(
                                "⇅ ${sortModes[sortIndex]}",
                                color = GoldTarnished, fontSize = 10.sp, fontFamily = CinzelFamily,
                                fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    val showFolderSection = !showArchive && !searching

                    if (openFolder != null) {
                        // ── Open folder banner ─────────────────────────────
                        // The open folder is the rail's one featured surface: glass, its
                        // colour as a tint, a molten edge, its rune engraved behind.
                        val accent = parseNoteColor(openFolder.colorHex) ?: GoldTarnished
                        val bannerShape = RoundedCornerShape(14.dp)
                        Box(
                            Modifier.fillMaxWidth()
                                .clip(bannerShape)
                                .background(NoteGlass)
                                .background(Brush.horizontalGradient(listOf(accent.copy(0.16f), accent.copy(0.03f))))
                                .moltenEdge(14.dp, rest = accent.copy(0.30f), offset = 0.2f)
                        ) {
                            Text(
                                openFolder.glyph,
                                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 70.dp),
                                color = accent.copy(0.10f), fontSize = 40.sp, fontFamily = CinzelFamily
                            )
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "←", color = TextSubtle, fontSize = 15.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(7.dp))
                                        .clickable { openFolderKey = openFolder.parentKey }
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(openFolder.glyph, color = accent, fontSize = 16.sp)
                                Spacer(Modifier.width(9.dp))
                                Column(Modifier.weight(1f)) {
                                    // Where it sits, so two called "Bills" can be told apart.
                                    openFolder.parent?.let {
                                        Text(
                                            "$it ›", color = TextSubtle, fontSize = 11.sp,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        openFolder.leaf,
                                        color = GoldIce, fontSize = 13.sp, fontFamily = CinzelFamily,
                                        fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(7.dp))
                                        .clickable { lockDialogFor = openFolder }
                                        .padding(5.dp)
                                ) {
                                    Icon(
                                        if (openFolder.locked) Icons.Default.Lock else Icons.Default.LockOpen,
                                        contentDescription = null,
                                        tint = if (openFolder.locked) AmberWarn else TextSubtle,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(7.dp))
                                        .clickable { settingsFor = openFolder }
                                        .padding(5.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Settings, contentDescription = null,
                                        tint = TextSubtle, modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }

                    if (listed.isEmpty() && sealedMatches.isEmpty() && !(showFolderSection && shelf.isNotEmpty())) {
                        if (openFolder != null && !searching) {
                            NewFolderTile("NEW SUB-FOLDER", compact = true, modifier = Modifier.fillMaxWidth()) { showNewFolder = true }
                        }
                        EmptyState(
                            "ᚱ",
                            when {
                                openFolder != null -> "EMPTY FOLDER"
                                showArchive && notes.none { it.isArchived } -> "ARCHIVE EMPTY"
                                notes.isEmpty() -> "NO NOTES"
                                else -> "NO MATCHES"
                            },
                            when {
                                openFolder != null -> "Move notes here, or create one with +"
                                showArchive && notes.none { it.isArchived } -> "Archived notes rest here"
                                notes.isEmpty() -> "Create one, or import a Migration Seal"
                                else -> "Try a different search"
                            }
                        )
                    } else {
                        val pinnedCount = listed.count { it.isPinned }
                        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                            if (showFolderSection) {
                                if (openFolder == null || shelf.isNotEmpty()) item(key = "tag-folders") {
                                    ListSectionTag(if (openFolder == null) "FOLDERS" else "SUB-FOLDERS", GoldTarnished)
                                }
                                val newLabel = if (openFolder == null) "NEW FOLDER" else "NEW SUB-FOLDER"
                                // Folder tiles two abreast; the "new folder" slot closes the
                                // grid (null). Each row is keyed by its first folder — unique,
                                // since folder keys are — and the lone new-folder row has its
                                // own key outside the "folders:" namespace.
                                val cells: List<FolderRowData?> = shelf + listOf(null)
                                cells.chunked(2).forEachIndexed { rowIndex, pair ->
                                    val first = pair.first()
                                    item(key = if (first == null) "folder-new" else "folders:${first.key}") {
                                        if (first == null) {
                                            NewFolderTile(newLabel, compact = true, modifier = Modifier.fillMaxWidth()) { showNewFolder = true }
                                        } else {
                                            Row(
                                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                pair.forEachIndexed { col, view ->
                                                    if (view == null) {
                                                        NewFolderTile(newLabel, compact = false, modifier = Modifier.weight(1f)) { showNewFolder = true }
                                                    } else {
                                                        FolderTile(
                                                            view = view,
                                                            index = rowIndex * 2 + col,
                                                            modifier = Modifier.weight(1f),
                                                            onOpen = {
                                                                if (view.sealed) unseal(view) { openFolderKey = view.key }
                                                                else openFolderKey = view.key
                                                            },
                                                            onSettings = {
                                                                if (view.sealed) unseal(view) { settingsFor = view }
                                                                else settingsFor = view
                                                            }
                                                        )
                                                    }
                                                }
                                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }

                            sealedMatches.forEach { (view, hidden) ->
                                item(key = "sealed:${view.key}") {
                                    Row(
                                        Modifier.fillMaxWidth().padding(vertical = 3.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(NoteGlass)
                                            .background(AmberWarn.copy(0.05f))
                                            .rowSurface(false)
                                            .border(1.dp, AmberWarn.copy(0.30f), RoundedCornerShape(12.dp))
                                            .clickable { unseal(view) {} }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Lock, contentDescription = null, tint = AmberWarn, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(view.name, color = TextParchment, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                            Text(
                                                "$hidden sealed match${if (hidden == 1) "" else "es"} — click to unseal",
                                                color = AmberWarn.copy(0.75f), fontSize = 12.sp
                                            )
                                        }
                                    }
                                }
                            }

                            itemsIndexed(listed, key = { _, n -> n.id }) { index, note ->
                                if (openFolder == null && !showArchive && !searching) {
                                    if (pinnedCount > 0 && index == 0) ListSectionTag("ᛘ PINNED", GoldBright)
                                    if (index == pinnedCount) {
                                        ListSectionTag(if (pinnedCount > 0) "LOOSE NOTES" else "NOTES", TextSubtle)
                                    }
                                } else if (showFolderSection && shelf.isNotEmpty() && index == 0) {
                                    ListSectionTag("NOTES", TextSubtle)
                                }
                                NoteRow(
                                    note = note,
                                    selected = note.id == selectedId,
                                    marked = if (selectMode) note.id in selection else null,
                                    showFolder = openFolder?.key != folderKey(note.folder)
                                ) {
                                    if (selectMode) {
                                        selection = if (note.id in selection) selection - note.id else selection + note.id
                                    } else {
                                        selectedId = note.id
                                    }
                                }
                            }
                            item { Spacer(Modifier.height(70.dp)) }
                        }

                        // ── Bulk bar ───────────────────────────────────────
                        if (selectMode) {
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 8.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(NoteGlass)
                                    .border(1.dp, CyanGlow.copy(0.35f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${selection.size}",
                                    color = CyanGlow, fontSize = 15.sp,
                                    fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.width(8.dp))
                                BulkAction("MOVE", GoldTarnished, selection.isNotEmpty()) { showMovePicker = true }
                                BulkAction("PIN", GoldBright, selection.isNotEmpty()) {
                                    val allPinned = selection.all { id -> notes.firstOrNull { it.id == id }?.isPinned == true }
                                    state.pinNotes(selection, !allPinned); selection = setOf()
                                }
                                BulkAction(
                                    if (showArchive) "RESTORE" else "ARCHIVE", PurpleMystic, selection.isNotEmpty()
                                ) {
                                    state.archiveNotes(selection, !showArchive); selection = setOf()
                                }
                                BulkAction("DELETE", ExpenseRed, selection.isNotEmpty()) { confirmBulkDelete = true }
                            }
                        }
                    }
                }

                Box(Modifier.weight(1f).fillMaxHeight().padding(32.dp)) {
                    if (selected == null) EmptyState("ᚱ", "NOTHING SELECTED", "Choose a note")
                    else NoteReader(state, selected) { state.panels.open(PanelRequest.Note(selected)) }
                }
            }
        }

        Box(Modifier.align(Alignment.BottomEnd).padding(28.dp)) {
            AddButton(onClick = {
                // A note created inside an open folder starts filed in it.
                state.panels.open(PanelRequest.Note(null, prefillFolder = openFolder?.name))
            })
        }

        // ── Dialogs ────────────────────────────────────────────────────────
        passcodeAsk?.let { view ->
            FolderPasscodeDialog(
                state = state,
                folder = view,
                onUnsealed = {
                    state.markFolderUnlocked(view.name)
                    passcodeAsk = null
                    pendingUnseal?.invoke(); pendingUnseal = null
                },
                onDismiss = { passcodeAsk = null; pendingUnseal = null }
            )
        }

        curtainAsk?.let { view ->
            CurtainDialog(
                folder = view,
                onReveal = {
                    state.markFolderUnlocked(view.name)
                    curtainAsk = null
                    pendingUnseal?.invoke(); pendingUnseal = null
                },
                onDismiss = { curtainAsk = null; pendingUnseal = null }
            )
        }

        lockDialogFor?.let { view ->
            FolderLockDialog(
                folder = view,
                onApply = { locked, passcode ->
                    state.setFolderLock(view.entity(), locked, passcode)
                    if (locked) state.markFolderUnlocked(view.name)
                    lockDialogFor = null
                },
                onDismiss = { lockDialogFor = null }
            )
        }

        // A folder can go into any that is open to you, except itself and its own inside.
        val homes = folders.filter { !it.sealed && !it.hidden }

        settingsFor?.let { view ->
            FolderSettingsDialog(
                folder = view,
                homes = homes.filter { it.key != view.key && !FolderTree.isInside(it.name, view.name) },
                takenKeys = folders.map { it.key }.toSet() - view.key,
                onApply = { newName, glyph, colorHex ->
                    val styled = view.entity().copy(glyph = glyph, colorHex = colorHex)
                    if (newName != view.name && newName.isNotBlank()) {
                        state.renameFolder(styled, newName)
                        if (openFolderKey == view.key) openFolderKey = folderKey(newName)
                    } else {
                        state.saveFolder(styled)
                    }
                    settingsFor = null
                },
                onDelete = {
                    state.deleteFolder(view.entity())
                    if (openFolderKey == view.key) openFolderKey = view.parentKey
                    settingsFor = null
                },
                onDismiss = { settingsFor = null }
            )
        }

        if (showNewFolder) {
            NewFolderDialog(
                homes = homes,
                startIn = openFolder?.name,
                takenKeys = folders.map { it.key }.toSet(),
                onCreate = { name, glyph, colorHex ->
                    state.saveFolder(FolderEntity(name = name, glyph = glyph, colorHex = colorHex))
                    showNewFolder = false
                },
                onDismiss = { showNewFolder = false }
            )
        }

        if (showMovePicker) {
            MoveNotesDialog(
                folders = folders.filter { !it.hidden },
                inside = openFolder,
                count = selection.size,
                onPick = { folderName ->
                    state.moveNotesToFolder(selection, folderName)
                    selection = setOf()
                    showMovePicker = false
                },
                onDismiss = { showMovePicker = false }
            )
        }

        if (confirmBulkDelete) {
            ConfirmDelete(
                itemName = "${selection.size} note${if (selection.size == 1) "" else "s"}",
                onConfirm = {
                    state.deleteNotes(selection)
                    selection = setOf()
                    confirmBulkDelete = false
                },
                onDismiss = { confirmBulkDelete = false }
            )
        }
    }
}

/**
 * What to do once a sealed folder is opened. Module state rather than remember:
 * the passcode dialog outlives the click that queued the intent.
 */
private var pendingUnseal: (() -> Unit)? = null

// ─────────────────────────────────────────────────────────────────────────────
//  Rail rows & chips
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun RailChip(label: String, selected: Boolean, color: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        Modifier
            .padding(end = 6.dp)
            .clip(shape)
            .background(
                if (selected) Brush.linearGradient(listOf(color.copy(0.22f), color.copy(0.07f)))
                else NoteGlass
            )
            .border(1.dp, if (selected) color.copy(0.55f) else GoldTarnished.copy(0.12f), shape)
            .clickable { onClick() }
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(
            label,
            color = if (selected) color else TextSubtle,
            fontSize = 10.sp,
            fontFamily = CinzelFamily,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.5.sp
        )
    }
}

@Composable
private fun BulkAction(label: String, color: Color, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier.padding(start = 6.dp)
            .clip(shape)
            .background(if (enabled) color.copy(0.12f) else Color.Transparent)
            .border(1.dp, if (enabled) color.copy(0.35f) else GoldTarnished.copy(0.08f), shape)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 9.dp, vertical = 6.dp)
    ) {
        Text(
            label,
            color = if (enabled) color else TextMuted.copy(0.6f),
            fontSize = 10.sp, fontFamily = CinzelFamily,
            fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp
        )
    }
}

/** Rail section label: Cinzel, wide-tracked, with a rule that fades out to the right. */
@Composable
private fun ListSectionTag(label: String, tint: Color) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = tint.copy(0.85f),
            fontSize = 10.sp,
            fontFamily = CinzelFamily,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 3.sp
        )
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier.weight(1f).height(1.dp)
                .background(Brush.horizontalGradient(listOf(tint.copy(0.25f), Color.Transparent)))
        )
    }
}

/**
 * A folder as a tile: black glass tinted with the folder's colour, its rune engraved
 * large behind, a molten edge lapping the border. Only the first [LIT_FOLDER_TILES]
 * run the edge at rest; the rest light up while the pointer is over them.
 */
@Composable
private fun FolderTile(
    view: FolderRowData,
    index: Int,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onSettings: () -> Unit
) {
    val accent = parseNoteColor(view.colorHex) ?: GoldTarnished
    val shape = RoundedCornerShape(14.dp)
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val lit = index < LIT_FOLDER_TILES || hovered
    Box(
        modifier
            .height(94.dp)
            .hoverTilt(4f)
            .clip(shape)
            .hoverable(hover)
            .background(NoteGlass)
            .background(Brush.linearGradient(listOf(accent.copy(0.10f), accent.copy(0.02f))))
            .then(
                if (lit) Modifier.moltenEdge(14.dp, rest = accent.copy(0.24f), offset = (index * 0.23f) % 1f)
                else Modifier.border(1.dp, accent.copy(0.20f), shape)
            )
            .clickable { onOpen() }
    ) {
        // The folder's rune, engraved: big, faint, cropped by the tile's corner.
        Text(
            view.glyph,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 10.dp).offset(y = 14.dp),
            color = accent.copy(0.10f),
            fontSize = 58.sp,
            fontFamily = CinzelFamily
        )
        Column(Modifier.fillMaxSize().padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(26.dp).clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(0.14f))
                        .border(1.dp, accent.copy(0.40f), RoundedCornerShape(8.dp)),
                    Alignment.Center
                ) {
                    Text(view.glyph, color = accent, fontSize = 13.sp)
                }
                Spacer(Modifier.weight(1f))
                if (view.children > 0 && !view.sealed) {
                    Icon(
                        Icons.Default.Folder, contentDescription = null,
                        tint = accent.copy(0.75f), modifier = Modifier.size(12.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        "${view.children}", color = accent.copy(0.9f), fontSize = 10.sp,
                        fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.width(5.dp))
                }
                if (view.locked) {
                    Icon(
                        Icons.Default.Lock, contentDescription = null,
                        tint = AmberWarn.copy(0.85f), modifier = Modifier.size(12.dp)
                    )
                    Spacer(Modifier.width(2.dp))
                }
                Box(
                    Modifier.clip(RoundedCornerShape(6.dp)).clickable { onSettings() }.padding(5.dp)
                ) {
                    Icon(
                        Icons.Default.Settings, contentDescription = null,
                        tint = TextSubtle.copy(0.7f), modifier = Modifier.size(13.dp)
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Text(
                view.leaf,
                color = TextParchment, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                if (view.sealed) "SEALED · ${view.count}"
                else "${view.count} NOTE${if (view.count == 1) "" else "S"}",
                color = if (view.sealed) AmberWarn.copy(0.85f) else TextSubtle,
                fontSize = 9.sp, fontFamily = CinzelFamily,
                fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp
            )
        }
    }
}

/** The empty slot that closes the folder grid — or a slim bar when it sits alone. */
@Composable
private fun NewFolderTile(label: String, compact: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(if (compact) 12.dp else 14.dp)
    Box(
        modifier
            .padding(vertical = if (compact) 4.dp else 0.dp)
            .height(if (compact) 40.dp else 94.dp)
            .clip(shape)
            .rowSurface(false)
            .border(1.dp, GoldTarnished.copy(0.20f), shape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        if (compact) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("+", color = GoldTarnished.copy(0.85f), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(10.dp))
                Text(
                    label, color = GoldTarnished.copy(0.85f), fontSize = 10.sp,
                    fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp
                )
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("+", color = GoldTarnished.copy(0.85f), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                Text(
                    label, color = GoldTarnished.copy(0.85f), fontSize = 10.sp,
                    fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp
                )
            }
        }
    }
}

@Composable
private fun NoteRow(
    note: ProphecyEntity,
    selected: Boolean,
    /** Null = not in select mode; true/false = marked state. */
    marked: Boolean?,
    showFolder: Boolean,
    onClick: () -> Unit
) {
    val sigil = sigilOf(note.sigil)
    val noteColor = parseNoteColor(note.colorHex)
    val accent = noteColor ?: sigil.color
    val shape = RoundedCornerShape(12.dp)
    Box(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Column(
            Modifier.fillMaxWidth()
                .clip(shape)
                .background(NoteGlass)
                // The note's own colour, as a tint washing in from the left.
                .then(
                    if (noteColor != null) Modifier.background(
                        Brush.horizontalGradient(listOf(noteColor.copy(0.16f), noteColor.copy(0.03f)))
                    ) else Modifier
                )
                .rowSurface(selected)
                // Static hairline — rows never run a sweeping edge.
                .border(
                    1.dp,
                    when {
                        selected -> GoldTarnished.copy(0.32f)
                        noteColor != null -> noteColor.copy(0.30f)
                        else -> GoldTarnished.copy(0.12f)
                    },
                    shape
                )
                .clickable { onClick() }
                .padding(start = 14.dp, end = 12.dp, top = 11.dp, bottom = 11.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (marked != null) {
                    Box(
                        Modifier.size(16.dp)
                            .clip(CircleShape)
                            .background(if (marked) CyanGlow else ObsidianInk)
                            .border(1.dp, if (marked) CyanGlow else GoldTarnished.copy(0.35f), CircleShape),
                        Alignment.Center
                    ) {
                        if (marked) Text("✓", color = BackgroundVoid, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Text(sigil.glyph, color = sigil.color, fontSize = 14.sp, modifier = Modifier.width(22.dp))
                Text(
                    note.title.ifBlank { "Untitled" },
                    color = if (selected) GoldIce else TextParchment,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (note.isLocked) {
                    Icon(
                        Icons.Default.Lock, contentDescription = null, tint = AmberWarn.copy(0.85f),
                        modifier = Modifier.padding(start = 4.dp).size(12.dp)
                    )
                }
                if (note.isPinned) {
                    Text("ᛘ", color = GoldBright, fontSize = 12.sp, modifier = Modifier.padding(start = 5.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            if (note.isLocked) {
                // A locked note's row never leaks its body.
                Text("Sealed note", color = AmberWarn.copy(0.65f), fontSize = 12.sp)
            } else {
                Text(
                    note.content.replace('\n', ' ').take(90),
                    color = TextSubtle,
                    fontSize = 12.sp,
                    maxLines = 2,
                    lineHeight = 16.sp
                )
            }
            val items = if (note.isChecklist()) note.checklistItems() else emptyList()
            if (items.isNotEmpty() && !note.isLocked) {
                Spacer(Modifier.height(7.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { NoteProgressTrack(note.checklistProgress(), accent) }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${items.count { it.done }}/${items.size}",
                        color = accent.copy(0.9f), fontSize = 10.sp,
                        fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
                    )
                }
            }
            val folder = note.folderName()
            if (showFolder && folder != null) {
                Spacer(Modifier.height(5.dp))
                Text("▸ $folder", color = accent.copy(0.75f), fontSize = 11.sp, maxLines = 1)
            }
        }
        // Left rail: gold when selected, otherwise the note's colour if it has one.
        if (selected || noteColor != null) {
            Box(Modifier.matchParentSize().padding(vertical = 10.dp)) {
                Box(
                    Modifier.width(3.dp).fillMaxHeight()
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            if (selected) Brush.verticalGradient(listOf(MoltenGold, GoldDark))
                            else Brush.verticalGradient(listOf(accent, accent.copy(0.25f)))
                        )
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Folder dialogs
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun DialogShell(
    title: String,
    tint: Color = GoldTarnished,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        // Black glass with a molten edge (one dialog at a time, so it may run); the
        // tint colours the edge's rest so a sealing dialog still reads amber.
        Box(
            Modifier.width(400.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(NoteGlass)
                .moltenEdge(18.dp, rest = tint.copy(0.32f), offset = 0.1f)
        ) {
            Text(
                "ᛟ",
                modifier = Modifier.align(Alignment.TopEnd).padding(end = 18.dp),
                color = GoldTarnished.copy(0.07f), fontSize = 64.sp, fontFamily = CinzelFamily
            )
            Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 20.dp)) {
                Text(
                    title,
                    style = TextStyle(brush = GoldInscription),
                    fontSize = 15.sp, fontFamily = CinzelFamily,
                    fontWeight = FontWeight.Bold, letterSpacing = 3.sp
                )
                Spacer(Modifier.height(14.dp))
                content()
            }
        }
    }
}

@Composable
private fun ShellField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    accent: Color = GoldTarnished,
    masked: Boolean = false
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        Modifier.fillMaxWidth().height(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(NoteGlass)
            .border(1.dp, if (focused) GoldTarnished.copy(0.7f) else accent.copy(0.25f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(
                color = TextParchment, fontSize = 14.sp,
                fontFamily = CormorantFamily, fontWeight = FontWeight.SemiBold
            ),
            cursorBrush = SolidColor(MoltenGold),
            interactionSource = interaction,
            visualTransformation = if (masked) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                if (value.isEmpty()) Text(placeholder, color = TextMuted, fontSize = 13.sp)
                inner()
            }
        )
    }
}

@Composable
private fun ShellActions(
    confirmLabel: String,
    confirmEnabled: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onDismiss) {
            Text(
                "CANCEL", color = TextSubtle, fontSize = 11.sp, fontFamily = CinzelFamily,
                fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp
            )
        }
        Spacer(Modifier.width(6.dp))
        GoldShellButton(confirmLabel, confirmEnabled, onConfirm)
    }
}

/** Inline gold button: inscription-gold fill, Cinzel label; black glass when disabled. */
@Composable
private fun GoldShellButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        Modifier.clip(shape)
            .background(if (enabled) GoldInscription else NoteGlass)
            .then(if (enabled) Modifier else Modifier.border(1.dp, GoldTarnished.copy(0.12f), shape))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 18.dp, vertical = 9.dp)
    ) {
        Text(
            label,
            color = if (enabled) ObsidianInk else TextMuted,
            fontSize = 11.sp, fontFamily = CinzelFamily,
            fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp
        )
    }
}

@Composable
private fun GlyphRow(selected: String, accent: Color, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        NoteFolders.GLYPHS.forEach { glyph ->
            val on = glyph == selected
            Box(
                Modifier.padding(end = 8.dp).size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (on) Brush.linearGradient(listOf(accent.copy(0.22f), accent.copy(0.07f))) else NoteGlass)
                    .border(1.dp, if (on) accent.copy(0.55f) else GoldTarnished.copy(0.12f), RoundedCornerShape(10.dp))
                    .clickable { onSelect(glyph) },
                Alignment.Center
            ) {
                Text(glyph, color = if (on) accent else TextSubtle, fontSize = 15.sp)
            }
        }
    }
}

@Composable
private fun ColorRow(selected: String?, onSelect: (String?) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        noteColorChoices.forEach { choice ->
            val swatch = parseNoteColor(choice)
            val on = selected == choice
            Box(
                Modifier.padding(end = 8.dp).size(26.dp)
                    .clip(CircleShape)
                    .background(swatch?.copy(0.85f) ?: ObsidianInk)
                    .border(if (on) 2.dp else 1.dp, if (on) GoldIce else GoldTarnished.copy(0.18f), CircleShape)
                    .clickable { onSelect(choice) },
                Alignment.Center
            ) {
                if (swatch == null) Text("⌀", color = if (on) GoldIce else TextMuted, fontSize = 11.sp)
                else if (on) Text("✓", color = GoldIce, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Which folder this one sits in — how a sub-folder is made, moved and brought back out. */
@Composable
private fun HomeRow(homes: List<FolderRowData>, selected: String?, onSelect: (String?) -> Unit) {
    if (homes.isEmpty()) return
    Text(
        "INSIDE", color = GoldTarnished.copy(0.85f), fontSize = 10.sp,
        fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp
    )
    Spacer(Modifier.height(6.dp))
    // Wraps rather than scrolls: a mouse has no sideways swipe.
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(
        Modifier.fillMaxWidth().heightIn(max = 120.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        RailChip("NONE", selected == null, GoldTarnished) { onSelect(null) }
        homes.forEach { home ->
            RailChip(home.name, folderKey(selected) == home.key, GoldTarnished) { onSelect(home.name) }
        }
    }
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun NewFolderDialog(
    homes: List<FolderRowData>,
    /** The open folder, where a new one starts; null at the top. */
    startIn: String?,
    takenKeys: Set<String>,
    onCreate: (name: String, glyph: String, colorHex: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var glyph by remember { mutableStateOf(NoteFolders.DEFAULT_GLYPH) }
    var colorHex by remember { mutableStateOf<String?>(null) }
    var home by remember { mutableStateOf(startIn) }
    val path = FolderTree.child(home, name)
    val clash = folderKey(name) != null && folderKey(path) in takenKeys

    DialogShell(if (home == null) "NEW FOLDER" else "NEW SUB-FOLDER", onDismiss = onDismiss) {
        ShellField(name, { name = it }, "Folder name…")
        if (clash) {
            Spacer(Modifier.height(6.dp))
            Text(
                "A folder with this name already exists " + (home?.let { "in $it." } ?: "here."),
                color = ExpenseRed, fontSize = 12.sp
            )
        }
        Spacer(Modifier.height(12.dp))
        HomeRow(homes, home) { home = it }
        GlyphRow(glyph, parseNoteColor(colorHex) ?: GoldTarnished) { glyph = it }
        Spacer(Modifier.height(10.dp))
        ColorRow(colorHex) { colorHex = it }
        Spacer(Modifier.height(16.dp))
        ShellActions("CREATE", folderKey(name) != null && !clash, { onCreate(path, glyph, colorHex) }, onDismiss)
    }
}

@Composable
private fun FolderSettingsDialog(
    folder: FolderRowData,
    homes: List<FolderRowData>,
    takenKeys: Set<String>,
    /** The new name is the full path. */
    onApply: (newName: String, glyph: String, colorHex: String?) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(folder.leaf) }
    var home by remember { mutableStateOf(folder.parent) }
    var glyph by remember { mutableStateOf(folder.glyph) }
    var colorHex by remember { mutableStateOf(folder.colorHex) }
    var confirmDelete by remember { mutableStateOf(false) }
    val path = FolderTree.child(home, name)
    val clash = folderKey(name) != null && folderKey(path) in takenKeys

    DialogShell("FOLDER SETTINGS", onDismiss = onDismiss) {
        ShellField(name, { name = it }, "Name")
        if (clash) {
            Spacer(Modifier.height(6.dp))
            Text(
                "Another folder already bears this name " + (home?.let { "in $it." } ?: "here."),
                color = ExpenseRed, fontSize = 12.sp
            )
        }
        Spacer(Modifier.height(12.dp))
        HomeRow(homes, home) { home = it }
        GlyphRow(glyph, parseNoteColor(colorHex) ?: GoldTarnished) { glyph = it }
        Spacer(Modifier.height(10.dp))
        ColorRow(colorHex) { colorHex = it }
        Spacer(Modifier.height(14.dp))
        Text(
            "DELETE FOLDER — " + when {
                folder.parent != null -> "what it holds moves up to ${folder.parent}"
                folder.children > 0 -> "its notes and sub-folders come out"
                else -> "its notes go loose"
            } + ", nothing is deleted",
            color = ExpenseRed.copy(0.85f), fontSize = 10.sp, fontFamily = CinzelFamily,
            fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { confirmDelete = true }
                .padding(vertical = 6.dp)
        )
        Spacer(Modifier.height(10.dp))
        ShellActions("APPLY", folderKey(name) != null && !clash, { onApply(path, glyph, colorHex) }, onDismiss)
    }

    if (confirmDelete) {
        ConfirmDelete(
            itemName = "the folder \"${folder.leaf}\" (notes survive)",
            onConfirm = { confirmDelete = false; onDelete() },
            onDismiss = { confirmDelete = false }
        )
    }
}

@Composable
private fun FolderLockDialog(
    folder: FolderRowData,
    onApply: (locked: Boolean, passcode: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var locked by remember { mutableStateOf(folder.locked) }
    var passcode by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val hasExistingPasscode = folder.record?.hasPasscode() == true

    val passcodeError = when {
        !locked || passcode.isEmpty() -> null
        passcode.length < NoteFolders.MIN_PASSCODE -> "At least ${NoteFolders.MIN_PASSCODE} characters."
        passcode != confirm -> "The two entries differ."
        else -> null
    }

    DialogShell("SEAL THIS FOLDER", tint = AmberWarn, onDismiss = onDismiss) {
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (locked) Brush.linearGradient(listOf(AmberWarn.copy(0.18f), AmberWarn.copy(0.05f)))
                    else NoteGlass
                )
                .border(1.dp, if (locked) AmberWarn.copy(0.45f) else GoldTarnished.copy(0.14f), RoundedCornerShape(10.dp))
                .clickable { locked = !locked }
                .padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (locked) Icons.Default.Lock else Icons.Default.LockOpen, contentDescription = null,
                tint = if (locked) AmberWarn else TextSubtle, modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                if (locked) "SEALED" else "UNSEALED",
                color = if (locked) AmberWarn else TextSubtle,
                fontSize = 11.sp, fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold, letterSpacing = 2.5.sp
            )
        }
        if (locked) {
            Spacer(Modifier.height(12.dp))
            Text(
                if (hasExistingPasscode) "PASSCODE — leave blank to keep the current one"
                else "PASSCODE — optional but recommended here",
                color = AmberWarn.copy(0.85f), fontSize = 9.sp, letterSpacing = 1.5.sp,
                fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(8.dp))
            ShellField(passcode, { passcode = it }, "Passcode", AmberWarn, masked = true)
            Spacer(Modifier.height(8.dp))
            ShellField(confirm, { confirm = it }, "Confirm passcode", AmberWarn, masked = true)
            if (passcodeError != null) {
                Spacer(Modifier.height(6.dp))
                Text(passcodeError, color = ExpenseRed, fontSize = 12.sp)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "A passcode seals the folder on every device. Without one, this desktop can " +
                    "only draw a curtain — it has no fingerprint reader — while the phone still " +
                    "demands biometrics. Forgotten passcodes are recovered with the vault master " +
                    "password here, or a fingerprint on the phone. The seal guards the screen; " +
                    "the vault itself is already encrypted.",
                color = TextSubtle, fontSize = 12.sp, lineHeight = 17.sp
            )
        }
        Spacer(Modifier.height(14.dp))
        ShellActions(
            if (locked) "SEAL" else "UNSEAL",
            passcodeError == null,
            // Blank passcode means "keep whatever is set".
            { onApply(locked, passcode.takeIf { it.isNotEmpty() }) },
            onDismiss
        )
    }
}

@Composable
private fun FolderPasscodeDialog(
    state: AppState,
    folder: FolderRowData,
    onUnsealed: () -> Unit,
    onDismiss: () -> Unit
) {
    var entry by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun attempt() {
        val record = folder.record ?: return
        if (record.verifyPasscode(entry)) {
            onUnsealed()
            return
        }
        // Recovery path: the vault master password proves ownership. Argon2id takes
        // about a second, so it runs off the UI thread behind a "checking" state.
        checking = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) { state.verifyMasterPassword(entry.toCharArray()) }
            checking = false
            if (ok) onUnsealed() else wrong = true
        }
    }

    DialogShell("SEALED FOLDER", tint = AmberWarn, onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(folder.glyph, color = parseNoteColor(folder.colorHex) ?: AmberWarn, fontSize = 18.sp)
            Spacer(Modifier.width(9.dp))
            Text(folder.name, color = TextParchment, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
        ShellField(entry, { entry = it; wrong = false }, "Passcode — or the vault master password", AmberWarn, masked = true)
        if (wrong) {
            Spacer(Modifier.height(6.dp))
            Text("Neither the passcode nor the master password.", color = ExpenseRed, fontSize = 12.sp)
        }
        if (checking) {
            Spacer(Modifier.height(6.dp))
            Text("Checking…", color = TextSubtle, fontSize = 12.sp)
        }
        Spacer(Modifier.height(14.dp))
        ShellActions("UNSEAL", entry.isNotEmpty() && !checking, { attempt() }, onDismiss)
    }
}

@Composable
private fun CurtainDialog(folder: FolderRowData, onReveal: () -> Unit, onDismiss: () -> Unit) {
    DialogShell("SEALED FOLDER", tint = AmberWarn, onDismiss = onDismiss) {
        Text(
            "\"${folder.name}\" is sealed without a passcode. On the phone that means a " +
                "fingerprint; this desktop has no biometrics, and your vault password already " +
                "proved ownership — so here the seal is a curtain. Add a passcode (🔒 in the " +
                "folder banner) to enforce it on this machine too.",
            color = TextSubtle, fontSize = 13.sp, lineHeight = 19.sp
        )
        Spacer(Modifier.height(16.dp))
        ShellActions("DRAW BACK THE CURTAIN", true, onReveal, onDismiss)
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Move dialog
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun MoveNotesDialog(
    folders: List<FolderRowData>,
    /** The open folder: a new one typed here is made inside it. */
    inside: FolderRowData?,
    count: Int,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    var newName by remember { mutableStateOf("") }

    DialogShell("MOVE $count NOTE${if (count == 1) "" else "S"}", onDismiss = onDismiss) {
        Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .rowSurface(false)
                    .clickable { onPick(null) }
                    .padding(horizontal = 8.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("⌀", color = TextMuted, fontSize = 13.sp, modifier = Modifier.width(24.dp))
                Text("No folder — loose notes", color = TextSubtle, fontSize = 14.sp)
            }
            folders.forEach { view ->
                val accent = parseNoteColor(view.colorHex) ?: GoldTarnished
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .rowSurface(false)
                        .clickable { onPick(view.name) }
                        // Sub-folders step in under their parent; the list is already in tree order.
                        .padding(start = 8.dp + 18.dp * (view.depth - 1).coerceAtMost(6), end = 8.dp)
                        .padding(vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(view.glyph, color = accent, fontSize = 14.sp, modifier = Modifier.width(24.dp))
                    Text(view.leaf, color = TextParchment, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1)
                    if (view.locked) {
                        Icon(
                            Icons.Default.Lock, contentDescription = null,
                            tint = AmberWarn.copy(0.85f), modifier = Modifier.size(11.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        "${view.count}", color = TextSubtle, fontSize = 11.sp,
                        fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier.fillMaxWidth().height(1.dp)
                .background(Brush.horizontalGradient(listOf(GoldTarnished.copy(0.25f), Color.Transparent)))
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                ShellField(newName, { newName = it }, if (inside == null) "…or a new folder" else "…or a new sub-folder of ${inside.leaf}")
            }
            Spacer(Modifier.width(8.dp))
            GoldShellButton("MOVE", newName.isNotBlank()) { onPick(FolderTree.child(inside?.name, newName)) }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Reader (unchanged behaviour: live checklist, curtain for locked notes)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun NoteReader(state: AppState, note: ProphecyEntity, onEdit: () -> Unit) {
    val sigil = sigilOf(note.sigil)
    val accent = parseNoteColor(note.colorHex) ?: sigil.color
    val checklist = note.isChecklist()
    val items = if (checklist) note.checklistItems() else emptyList()
    val words = remember(note.content) {
        note.content.split(Regex("\\s+")).count { it.isNotBlank() }
    }

    // The vault password already stood between the user and this note; the per-note
    // lock here is a curtain, not a second door — but it keeps a shared screen from
    // showing the body until it is deliberately drawn back. Collapses on reselection.
    var revealed by remember(note.id) { mutableStateOf(!note.isLocked) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        // ── Hero: the open note as a featured card ──────────────────────────
        // Black glass washed with the note's colour, a molten edge, and the sigil's
        // rune engraved large in the corner.
        val heroShape = RoundedCornerShape(18.dp)
        Box(
            Modifier.fillMaxWidth()
                .clip(heroShape)
                .background(NoteGlass)
                .background(Brush.horizontalGradient(listOf(accent.copy(0.12f), Color.Transparent)))
                .moltenEdge(18.dp, rest = accent.copy(0.22f), offset = 0.45f)
        ) {
            Text(
                sigil.glyph,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 28.dp).offset(y = 34.dp),
                color = accent.copy(0.07f),
                fontSize = 120.sp,
                fontFamily = CinzelFamily
            )
            Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 16.dp, top = 18.dp, bottom = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(50.dp).clip(RoundedCornerShape(14.dp))
                        .background(sigil.color.copy(0.12f))
                        .border(1.dp, sigil.color.copy(0.40f), RoundedCornerShape(14.dp)),
                    Alignment.Center
                ) {
                    Text(sigil.glyph, color = sigil.color, fontSize = 26.sp)
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        note.title.ifBlank { "Untitled" },
                        style = TextStyle(brush = GoldInscription),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = CinzelFamily,
                        letterSpacing = 1.sp
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        listOfNotNull(
                            sigil.name,
                            note.folderName()?.let { "▸ $it" },
                            dateFormat.format(Date(note.timestamp)),
                            if (note.isLocked) "🔒 locked" else null
                        ).joinToString(" · "),
                        color = TextSubtle,
                        fontSize = 10.sp,
                        fontFamily = CinzelFamily,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 2.sp
                    )
                }
                TextButton(onClick = { state.toggleNotePinned(note) }) {
                    Text(
                        if (note.isPinned) "ᛘ UNPIN" else "ᛘ PIN",
                        color = if (note.isPinned) GoldBright else TextSubtle,
                        fontSize = 11.sp, fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp
                    )
                }
                TextButton(onClick = { state.toggleNoteArchived(note) }) {
                    Text(
                        if (note.isArchived) "RESTORE" else "ARCHIVE",
                        color = PurpleMystic, fontSize = 11.sp, fontFamily = CinzelFamily,
                        fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp
                    )
                }
                TextButton(onClick = onEdit) {
                    Text(
                        "EDIT", color = accent, fontSize = 11.sp, fontFamily = CinzelFamily,
                        fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp
                    )
                }
                Spacer(Modifier.width(6.dp))
                CopyButton("${note.title}\n\n${note.content}", "note", accent)
            }
        }

        if (note.isArchived) {
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(NoteGlass)
                    .background(PurpleMystic.copy(0.08f))
                    .border(1.dp, PurpleMystic.copy(0.3f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 14.dp, vertical = 9.dp)
            ) {
                Text(
                    "This note is archived — it stays out of the main list until restored.",
                    color = PurpleMystic, fontSize = 13.sp
                )
            }
        }

        Spacer(Modifier.height(22.dp))
        Box(
            Modifier.widthIn(max = 720.dp).fillMaxWidth().height(1.dp)
                .background(Brush.horizontalGradient(listOf(accent.copy(0.35f), Color.Transparent)))
        )
        Spacer(Modifier.height(22.dp))

        if (!revealed) {
            // The curtain: a sealed panel, amber-edged, until deliberately drawn back.
            Column(
                Modifier.widthIn(max = 720.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(NoteGlass)
                    .background(AmberWarn.copy(0.04f))
                    .border(1.dp, AmberWarn.copy(0.25f), RoundedCornerShape(16.dp))
                    .padding(vertical = 34.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = AmberWarn, modifier = Modifier.size(30.dp))
                Spacer(Modifier.height(12.dp))
                Text(
                    "SEALED INSCRIPTION", color = AmberWarn, fontSize = 12.sp, letterSpacing = 4.sp,
                    fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(16.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(10.dp))
                        .background(Brush.linearGradient(listOf(AmberWarn.copy(0.20f), AmberWarn.copy(0.07f))))
                        .border(1.dp, AmberWarn.copy(0.45f), RoundedCornerShape(10.dp))
                        .clickable { revealed = true }
                        .padding(horizontal = 20.dp, vertical = 9.dp)
                ) {
                    Text(
                        "REVEAL", color = AmberWarn, fontSize = 11.sp, letterSpacing = 3.sp,
                        fontFamily = CinzelFamily, fontWeight = FontWeight.Bold
                    )
                }
            }
        } else if (checklist) {
            if (items.isNotEmpty()) {
                Row(
                    Modifier.widthIn(max = 720.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val done = items.count { it.done }
                    Text(
                        "$done OF ${items.size} COMPLETE",
                        color = if (done == items.size) IncomeGreen else accent.copy(0.9f),
                        fontSize = 10.sp, fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold, letterSpacing = 2.5.sp
                    )
                    Spacer(Modifier.weight(1f))
                    if (done > 0) {
                        Text(
                            "UNCHECK ALL",
                            color = TextSubtle, fontSize = 10.sp, letterSpacing = 1.5.sp,
                            fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { state.setNoteChecklist(note, items.map { it.copy(done = false) }) }
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                        Text(
                            "CLEAR DONE",
                            color = ExpenseRed.copy(0.85f), fontSize = 10.sp, letterSpacing = 1.5.sp,
                            fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { state.setNoteChecklist(note, items.filter { !it.done }) }
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Box(Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                    NoteProgressTrack(note.checklistProgress(), accent, height = 4.dp)
                }
                Spacer(Modifier.height(14.dp))
            }
            Column(Modifier.widthIn(max = 720.dp)) {
                items.forEachIndexed { index, item ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(9.dp))
                            .rowSurface(false)
                            .clickable {
                                state.setNoteChecklist(
                                    note,
                                    items.toMutableList().also { it[index] = item.copy(done = !item.done) }
                                )
                            }
                            .padding(horizontal = 6.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(20.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (item.done) accent.copy(0.18f) else ObsidianInk)
                                .border(
                                    1.dp,
                                    if (item.done) accent.copy(0.55f) else GoldTarnished.copy(0.28f),
                                    RoundedCornerShape(6.dp)
                                ),
                            Alignment.Center
                        ) {
                            if (item.done) Text("✓", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            item.text,
                            color = if (item.done) TextMuted else TextParchment,
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                            textDecoration = if (item.done) TextDecoration.LineThrough else null
                        )
                    }
                }
                if (items.isEmpty()) {
                    Text("This checklist is empty — edit it to add steps.", color = TextSubtle, fontSize = 14.sp)
                }
            }
        } else {
            // Constrained measure — full-width prose on a wide monitor is unreadable.
            Text(
                note.content.ifBlank { "This note is empty." },
                color = TextParchment,
                fontSize = 15.sp,
                lineHeight = 24.sp,
                modifier = Modifier.widthIn(max = 720.dp)
            )
        }

        Spacer(Modifier.height(26.dp))
        if (revealed) {
            Text(
                if (checklist) "${items.size} steps · ${items.count { it.done }} done"
                else "$words words · ${note.content.length} characters",
                color = TextMuted,
                fontSize = 12.sp
            )
        }
        Spacer(Modifier.height(20.dp))
    }
}
