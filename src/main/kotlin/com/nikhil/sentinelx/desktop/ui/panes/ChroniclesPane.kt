package com.nikhil.sentinelx.desktop.ui.panes

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nikhil.sentinelx.desktop.core.format.ChronicleEntity
import com.nikhil.sentinelx.desktop.core.format.pageFilenames
import com.nikhil.sentinelx.desktop.ui.AppState
import com.nikhil.sentinelx.desktop.ui.PanelRequest
import com.nikhil.sentinelx.desktop.ui.Section
import com.nikhil.sentinelx.desktop.ui.components.*
import com.nikhil.sentinelx.desktop.ui.theme.*

/**
 * Multi-page scanned documents.
 *
 * This is the pane that most justifies a desktop build: a degree certificate or a
 * multi-page contract is nearly unreadable on a phone, and genuinely comfortable on
 * a monitor. Pages advance with the arrow keys, so reading through a document never
 * requires touching the mouse.
 */
@Composable
fun ChroniclesPane(state: AppState) {
    var query by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf<Int?>(null) }

    val chronicles = state.backup.chronicles
    val filtered = remember(chronicles, query) {
        if (query.isBlank()) chronicles
        else chronicles.filter {
            it.title.contains(query, true) ||
                it.authority.contains(query, true) ||
                it.year.contains(query, true)
        }
    }.sortedByDescending { it.timestamp }

    val selected = filtered.firstOrNull { it.id == selectedId }
        ?: filtered.firstOrNull().also { selectedId = it?.id }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        PaneHeader("Chronicles", "${chronicles.size} documents") { TransferActions(state, Section.CHRONICLES) }

        Row(Modifier.fillMaxSize()) {
            Column(
                Modifier.width(300.dp).fillMaxHeight()
                    .listColumn()
                    .padding(horizontal = 18.dp)
            ) {
                SearchField(query, { query = it }, "Search title, authority, year")
                Spacer(Modifier.height(12.dp))

                if (filtered.isEmpty()) {
                    EmptyState(
                        "ᛀ",
                        if (chronicles.isEmpty()) "NO DOCUMENTS" else "NO MATCHES",
                        if (chronicles.isEmpty()) "Import a Migration Seal to begin" else "Try a different search"
                    )
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(filtered, key = { it.id }) { doc ->
                            ChronicleRow(doc, doc.id == selectedId) { selectedId = doc.id }
                        }
                        item { Spacer(Modifier.height(20.dp)) }
                    }
                }
            }

            Box(Modifier.weight(1f).fillMaxHeight()) {
                if (selected == null) EmptyState("ᛀ", "NOTHING SELECTED", "Choose a document")
                else ChronicleReader(selected, state) { state.panels.open(PanelRequest.Chronicle(selected)) }
            }
        }
    }

        Box(Modifier.align(Alignment.BottomEnd).padding(28.dp)) {
            AddButton(onClick = { state.panels.open(PanelRequest.Chronicle(null)) })
        }
    }
}

@Composable
private fun ChronicleRow(doc: ChronicleEntity, selected: Boolean, onClick: () -> Unit) {
    val pages = remember(doc.pages) { doc.pageFilenames().size }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp)
            .courtRow(selected)
            .clickable { onClick() }
            .padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BookSpine(accentFor(doc.title.ifBlank { "Untitled" }), selected)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                doc.title.ifBlank { "Untitled" },
                color = if (selected) MoltenGold else TextParchment,
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                listOfNotNull(
                    doc.authority.takeIf { it.isNotBlank() },
                    doc.year.takeIf { it.isNotBlank() }
                ).joinToString(" · "),
                color = TextSubtle, fontSize = 12.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (pages > 0) {
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.clip(CircleShape)
                    .border(1.dp, GoldTarnished.copy(0.22f), CircleShape)
                    .padding(horizontal = 8.dp, vertical = 1.dp)
            ) {
                Text(
                    "$pages", color = TextSubtle, fontSize = 10.sp,
                    fontFamily = CinzelFamily, fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/** The row's icon: a book spine in the volume's own colour, gilt bands and the rune. */
@Composable
private fun BookSpine(accent: Color, selected: Boolean) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        Modifier.size(width = 24.dp, height = 34.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(accent.copy(0.30f), accent.copy(0.08f))))
            .border(1.dp, accent.copy(0.42f), shape)
            .drawBehind {
                val band = GoldTarnished.copy(if (selected) 0.75f else 0.45f)
                val w = 1.dp.toPx()
                drawLine(band, Offset(0f, 5.dp.toPx()), Offset(size.width, 5.dp.toPx()), w)
                drawLine(band, Offset(0f, size.height - 5.dp.toPx()), Offset(size.width, size.height - 5.dp.toPx()), w)
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            "ᛀ", color = if (selected) MoltenGold else GoldTarnished, fontSize = 12.sp,
            fontFamily = CinzelFamily
        )
    }
}

@Composable
private fun ChronicleReader(doc: ChronicleEntity, state: AppState, onEdit: () -> Unit) {
    // Front image first if it isn't already among the pages, so the cover leads.
    val pages = remember(doc.id, doc.pages, doc.frontImageUri) {
        val listed = doc.pageFilenames()
        val front = doc.frontImageUri?.takeIf { it.isNotBlank() }
        if (front != null && front !in listed) listOf(front) + listed else listed
    }

    var index by remember(doc.id) { mutableStateOf(0) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(doc.id) { index = 0; focus.requestWhenReady() }

    fun move(delta: Int) {
        if (pages.isNotEmpty()) index = (index + delta).coerceIn(0, pages.lastIndex)
    }

    Column(
        Modifier.fillMaxSize()
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { event ->
                // Arrow keys page through. Consumed on KeyDown only, or a single
                // press would advance twice (down and up both fire).
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft, Key.PageUp -> { move(-1); true }
                    Key.DirectionRight, Key.PageDown, Key.Spacebar -> { move(1); true }
                    Key.Home -> { index = 0; true }
                    Key.MoveEnd -> { index = pages.lastIndex.coerceAtLeast(0); true }
                    else -> false
                }
            }
            .padding(horizontal = 28.dp, vertical = 22.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    doc.title.ifBlank { "Untitled" },
                    style = TextStyle(brush = GoldInscription),
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = CinzelFamily,
                    letterSpacing = 1.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    listOfNotNull(
                        doc.authority.takeIf { it.isNotBlank() },
                        doc.year.takeIf { it.isNotBlank() },
                        "${pages.size} page${if (pages.size == 1) "" else "s"}"
                    ).joinToString(" · ").uppercase(),
                    color = TextSubtle, fontSize = 10.sp, letterSpacing = 2.5.sp,
                    fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(12.dp))
            GhostButton("EDIT", onEdit)
            if (pages.size > 1) {
                Spacer(Modifier.width(12.dp))
                // Pager: a glass pill holding the arrows and the page count.
                Row(
                    Modifier.clip(RoundedCornerShape(12.dp))
                        .background(Brush.linearGradient(listOf(ObsidianGlassTop, ObsidianGlassBottom)))
                        .border(1.dp, GoldTarnished.copy(0.2f), RoundedCornerShape(12.dp)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { move(-1) }, enabled = index > 0, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.ChevronLeft, "Previous page", tint = if (index > 0) GoldTarnished else TextMuted)
                    }
                    Text(
                        "${index + 1} / ${pages.size}",
                        color = GoldIce, fontSize = 12.sp, letterSpacing = 1.sp,
                        fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                    IconButton(onClick = { move(1) }, enabled = index < pages.lastIndex, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Default.ChevronRight, "Next page",
                            tint = if (index < pages.lastIndex) GoldTarnished else TextMuted
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // The reading frame: black glass with a molten edge, the volume's rune engraved
        // in its corner, the page matted inside it.
        Box(
            Modifier.fillMaxWidth().weight(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(Brush.linearGradient(listOf(ObsidianGlassTop, ObsidianGlassBottom)))
                .moltenEdge(18.dp, rest = GoldTarnished.copy(0.16f))
        ) {
            Text(
                "ᛀ",
                modifier = Modifier.align(Alignment.TopEnd).padding(end = 18.dp, top = 4.dp),
                color = GoldTarnished.copy(0.07f),
                fontSize = 72.sp,
                fontFamily = CinzelFamily
            )
            if (pages.isEmpty()) {
                EmptyState("ᛀ", "NO PAGES", "This document has no scanned pages")
            } else {
                VaultImage(
                    fileName = pages.getOrNull(index),
                    loader = { state.readImage(it) },
                    modifier = Modifier.fillMaxSize().padding(14.dp),
                    contentScale = ContentScale.Fit
                )
            }
        }

        if (pages.size > 1) {
            Spacer(Modifier.height(14.dp))
            LazyRow(Modifier.fillMaxWidth().height(74.dp)) {
                items(pages.size) { i ->
                    PageThumb(i, i == index, pages[i], state) { index = i }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Kbd("←"); Spacer(Modifier.width(4.dp)); Kbd("→")
                Text("  to page  ·  ", color = TextMuted, fontSize = 12.sp)
                Kbd("HOME"); Text(" / ", color = TextMuted, fontSize = 12.sp); Kbd("END")
                Text("  to jump", color = TextMuted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun PageThumb(i: Int, current: Boolean, name: String, state: AppState, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    val edge by animateColorAsState(
        if (current) MoltenGold else GoldTarnished.copy(0.18f), spring(stiffness = 600f), label = "thumbEdge"
    )
    Box(
        Modifier.padding(end = 8.dp).width(56.dp).fillMaxHeight()
            .clip(shape)
            .border(if (current) 2.dp else 1.dp, edge, shape)
            .clickable { onClick() }
    ) {
        VaultImage(
            fileName = name,
            loader = { state.readImage(it) },
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        Box(
            Modifier.align(Alignment.BottomStart).padding(4.dp)
                .clip(CircleShape).background(ObsidianVoid.copy(0.85f))
                .padding(horizontal = 5.dp, vertical = 1.dp)
        ) {
            Text(
                "${i + 1}", color = if (current) MoltenGold else GoldIce, fontSize = 9.sp,
                fontFamily = CinzelFamily, fontWeight = FontWeight.Bold
            )
        }
    }
}

/** A key, engraved: the concept's keyboard hints. */
@Composable
private fun Kbd(key: String) {
    Box(
        Modifier.clip(RoundedCornerShape(5.dp))
            .border(1.dp, GoldTarnished.copy(0.25f), RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp)
    ) {
        Text(key, color = TextSubtle, fontSize = 10.sp, fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold)
    }
}

// ── Obsidian Court pieces local to this pane ────────────────────────────────────
// Mirrored privately in LoginsPane / CardsPane while the panes are restyled in
// parallel; candidates for Common.kt once that settles.

/**
 * List row in black glass: a static gold hairline that warms under the pointer, and
 * when selected the gold wash plus a molten rail on the left edge.
 */
@Composable
private fun Modifier.courtRow(selected: Boolean, shape: Shape = RoundedCornerShape(12.dp)): Modifier {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val edge by animateColorAsState(
        when {
            selected -> GoldTarnished.copy(0.32f)
            hovered -> GoldTarnished.copy(0.30f)
            else -> GoldTarnished.copy(0.12f)
        },
        spring(stiffness = 600f),
        label = "rowEdge"
    )
    val rail by animateFloatAsState(
        if (selected) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 500f), label = "rail"
    )
    return this
        .clip(shape)
        .background(Brush.linearGradient(listOf(ObsidianGlassTop, ObsidianGlassBottom)))
        .rowSurface(selected)
        .hoverable(hover)
        .border(1.dp, edge, shape)
        .drawWithContent {
            if (rail > 0f) {
                drawRect(
                    Brush.horizontalGradient(
                        listOf(GoldTarnished.copy(0.12f * rail), Color.Transparent),
                        endX = size.width * 0.6f
                    )
                )
            }
            drawContent()
            if (rail > 0f) {
                val inset = 10.dp.toPx()
                val full = size.height - 2 * inset
                val h = full * rail
                val top = inset + (full - h) / 2f
                drawRoundRect(
                    MoltenGold.copy(0.22f),
                    topLeft = Offset(0f, top - 2.dp.toPx()),
                    size = Size(7.dp.toPx(), h + 4.dp.toPx()),
                    cornerRadius = CornerRadius(4.dp.toPx())
                )
                drawRoundRect(
                    Brush.verticalGradient(listOf(MoltenGold, GoldDark), startY = top, endY = top + h),
                    topLeft = Offset(0f, top),
                    size = Size(3.dp.toPx(), h),
                    cornerRadius = CornerRadius(2.dp.toPx())
                )
            }
        }
}

/** The list column: deeper glass than the pane, with a fading gold seam on its right. */
private fun Modifier.listColumn(): Modifier = this
    .background(ObsidianVoid.copy(0.45f))
    .drawBehind {
        val x = size.width - 0.5.dp.toPx()
        drawLine(
            Brush.verticalGradient(listOf(GoldTarnished.copy(0.16f), GoldTarnished.copy(0.03f))),
            Offset(x, 0f), Offset(x, size.height), 1.dp.toPx()
        )
    }

/** Secondary action: gold hairline, Cinzel label, warm wash on hover. */
@Composable
private fun GhostButton(label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        Modifier.clip(shape)
            .rowSurface(false)
            .border(1.dp, GoldTarnished.copy(0.32f), shape)
            .clickable { onClick() }
            .padding(horizontal = 13.dp, vertical = 6.dp)
    ) {
        Text(
            label, color = GoldTarnished, fontSize = 10.sp, letterSpacing = 2.sp,
            fontFamily = CinzelFamily, fontWeight = FontWeight.Bold
        )
    }
}
