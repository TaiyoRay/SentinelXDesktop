package com.nikhil.sentinelx.desktop.ui.components

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.nikhil.sentinelx.desktop.core.format.MasterBackup
import com.nikhil.sentinelx.desktop.core.format.Bills
import com.nikhil.sentinelx.desktop.core.format.headline
import com.nikhil.sentinelx.desktop.core.format.businessDateOf
import com.nikhil.sentinelx.desktop.core.format.isPaid
import com.nikhil.sentinelx.desktop.core.format.displayGlyph
import com.nikhil.sentinelx.desktop.core.format.FolderTree
import com.nikhil.sentinelx.desktop.core.format.folderKey
import com.nikhil.sentinelx.desktop.core.format.folderName
import com.nikhil.sentinelx.desktop.ui.Section
import com.nikhil.sentinelx.desktop.ui.components.requestWhenReady
import com.nikhil.sentinelx.desktop.ui.theme.*
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One searchable thing from anywhere in the vault. */
data class PaletteEntry(
    val title: String,
    val subtitle: String,
    val section: Section,
    val glyph: String,
    val accent: Color,
    /** Copied straight to the clipboard on Enter, when there is an obvious secret. */
    val quickCopy: String? = null,
    val quickCopyLabel: String = "value"
)

/**
 * Builds the search index across every data type.
 *
 * The point is that one keystroke searches *everything* — a login, a card number, a
 * note, a document, a transaction — without first choosing a category. On a phone
 * you must navigate to the right screen before you can search it at all.
 *
 * [sealedFolders] are the locked folders not yet opened this session, as [folderKey]s.
 * Their notes are left out entirely — title included: hiding the contents while
 * indexing the names would leak exactly what the seal exists to hide. The folder
 * itself is still findable, marked sealed — but not the folders inside it.
 */
fun buildIndex(backup: MasterBackup, sealedFolders: Set<String> = emptySet()): List<PaletteEntry> = buildList {
    backup.logins.forEach {
        add(PaletteEntry(it.siteName, it.username, Section.LOGINS, "ᛗ", accentFor(it.siteName), it.password, "password"))
    }
    backup.artifacts.forEach {
        add(PaletteEntry(it.label1.ifBlank { it.type }, "${it.type} · ${it.label2}", Section.CARDS, "ᚠ", GoldTarnished, it.label2, "number"))
    }
    backup.noteFolders.forEach { folder ->
        if (FolderTree.gate(FolderTree.parent(folder.name), sealedFolders) != null) return@forEach
        val sealed = folderKey(folder.name) in sealedFolders
        add(
            PaletteEntry(
                folder.name,
                if (sealed) "Sealed tome" else "Note folder",
                Section.NOTES, folder.displayGlyph(), PurpleMystic
            )
        )
    }
    backup.prophecies.forEach {
        if (FolderTree.gate(it.folder, sealedFolders) != null) return@forEach
        // A locked note's body stays out of the index — the palette echoes subtitles
        // straight onto the screen, which is exactly what the lock exists to prevent.
        val preview = when {
            it.isLocked -> "Sealed note"
            else -> it.content.replace('\n', ' ').take(60)
        }
        val prefix = listOfNotNull(
            it.folderName(),
            "archived".takeIf { _ -> it.isArchived }
        ).joinToString(" · ")
        add(
            PaletteEntry(
                it.title.ifBlank { "Untitled" },
                if (prefix.isEmpty()) preview else "$prefix · $preview",
                Section.NOTES, "ᚱ", PurpleMystic
            )
        )
    }
    backup.chronicles.forEach {
        add(PaletteEntry(it.title.ifBlank { "Untitled" }, listOf(it.authority, it.year).filter { s -> s.isNotBlank() }.joinToString(" · "), Section.CHRONICLES, "ᛀ", GoldBright))
    }
    backup.accounts.forEach {
        add(PaletteEntry(it.name, "Account", Section.LEDGER, "ᚢ", IncomeGreen))
    }
    backup.ledger.forEach {
        add(PaletteEntry(it.title.ifBlank { "Untitled" }, "${it.category} · ${if (it.isIncoming) "+" else "−"}${it.amount}", Section.LEDGER, "ᚢ", if (it.isIncoming) IncomeGreen else ExpenseRed))
    }
    backup.bills.forEach {
        add(
            PaletteEntry(
                title = it.provider.ifBlank { Bills.label(it.billType) },
                subtitle = listOf(
                    Bills.label(it.billType),
                    it.headline().takeIf { h -> h != Bills.label(it.billType) }.orEmpty(),
                    "₹" + it.amount,
                    "due " + businessDateOf(it.dueDate).format(paletteDate),
                    if (it.isPaid()) "paid" else "unpaid"
                ).filter { part -> part.isNotBlank() }.joinToString(" · "),
                section = Section.BILLS,
                glyph = "ᛚ",
                accent = if (it.isPaid()) IncomeGreen else AmberWarn
            )
        )
    }
}

private val paletteDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

/**
 * Ranks matches so the useful ones surface first: a title that starts with the query
 * beats one that merely contains it, which beats a subtitle match. Without this,
 * searching "gi" puts a random transaction above Github.
 */
private fun score(entry: PaletteEntry, query: String): Int {
    val q = query.lowercase()
    val title = entry.title.lowercase()
    val sub = entry.subtitle.lowercase()
    return when {
        title == q -> 0
        title.startsWith(q) -> 1
        title.contains(q) -> 2
        sub.startsWith(q) -> 3
        sub.contains(q) -> 4
        else -> Int.MAX_VALUE
    }
}

@Composable
fun CommandPalette(
    index: List<PaletteEntry>,
    onDismiss: () -> Unit,
    onNavigate: (Section) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var cursor by remember { mutableStateOf(0) }
    val focus = remember { FocusRequester() }
    val listState = rememberLazyListState()

    val results = remember(index, query) {
        if (query.isBlank()) index.take(12)
        else index.map { it to score(it, query) }
            .filter { it.second != Int.MAX_VALUE }
            .sortedBy { it.second }
            .map { it.first }
            .take(40)
    }

    LaunchedEffect(query) { cursor = 0 }
    LaunchedEffect(cursor) { if (results.isNotEmpty()) listState.animateScrollToItem(cursor) }
    LaunchedEffect(Unit) { focus.requestWhenReady() }
    // Pops in: a quick blur-to-sharp scale, like the concept's palette.
    val appear = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 500f)) }

    fun choose(entry: PaletteEntry?) {
        entry ?: return
        entry.quickCopy?.takeIf { it.isNotBlank() }
            ?.let { SecureClipboard.copySensitive(entry.quickCopyLabel, it) }
        onNavigate(entry.section)
        onDismiss()
    }

    Popup(
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        Box(
            Modifier.fillMaxSize().background(BackgroundVoid.copy(0.72f)).clickable { onDismiss() },
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                Modifier
                    .padding(top = 110.dp)
                    .width(640.dp)
                    .graphicsLayer {
                        val a = appear.value
                        alpha = a.coerceIn(0f, 1f)
                        scaleX = 0.96f + 0.04f * a; scaleY = 0.96f + 0.04f * a
                        translationY = (1f - a) * -10.dp.toPx()
                    }
                    .blur(((1f - appear.value.coerceIn(0f, 1f)) * 6f).dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(ObsidianGlassTop, ObsidianGlassBottom)))
                    .moltenEdge(16.dp, rest = GoldTarnished.copy(0.3f))
                    // Swallow clicks so tapping the panel doesn't dismiss it.
                    .clickable(enabled = false) {}
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus)
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionDown -> {
                                    if (results.isNotEmpty()) cursor = (cursor + 1) % results.size; true
                                }
                                Key.DirectionUp -> {
                                    if (results.isNotEmpty()) cursor = (cursor - 1 + results.size) % results.size; true
                                }
                                Key.Enter, Key.NumPadEnter -> { choose(results.getOrNull(cursor)); true }
                                Key.Escape -> { onDismiss(); true }
                                else -> false
                            }
                        },
                    leadingIcon = { Text("⌕", color = GoldTarnished, fontSize = 18.sp) },
                    placeholder = { Text("Search the vault…", color = TextMuted, fontSize = 17.sp) },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(fontFamily = CormorantFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        focusedTextColor = TextParchment,
                        unfocusedTextColor = TextParchment,
                        cursorColor = MoltenGold,
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent
                    )
                )

                HorizontalDivider(color = GoldTarnished.copy(0.15f))

                if (results.isEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) {
                        Text("No matches", color = TextSubtle, fontSize = 15.sp)
                    }
                } else {
                    LazyColumn(state = listState, modifier = Modifier.heightIn(max = 380.dp)) {
                        itemsIndexed(results) { i, entry ->
                            PaletteRow(entry, i == cursor) { choose(entry) }
                        }
                    }
                }

                HorizontalDivider(color = GoldTarnished.copy(0.15f))
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Text("↑↓ navigate · ⏎ open & copy · esc close", color = TextSubtle, fontSize = 12.sp)
                    Spacer(Modifier.weight(1f))
                    Text("${results.size} RESULTS", color = TextSubtle, fontSize = 10.sp, fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                }
            }
        }
    }
}

@Composable
private fun PaletteRow(entry: PaletteEntry, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (active) GoldDim.copy(0.38f) else Color.Transparent)
            .drawBehind {
                // The active row carries the molten rail, as the sidebar does.
                if (active) drawRect(Brush.verticalGradient(listOf(MoltenGold, GoldDark)), size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height))
            }
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(entry.glyph, color = entry.accent, fontSize = 14.sp, modifier = Modifier.width(26.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.title,
                color = if (active) GoldIce else TextParchment,
                fontSize = 14.sp,
                fontFamily = CinzelFamily,
                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1
            )
            Text(entry.subtitle, color = TextSubtle, fontSize = 13.sp, maxLines = 1)
        }
        Text(entry.section.label.uppercase(), color = if (active) GoldTarnished else TextMuted, fontSize = 9.sp, fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
    }
}
