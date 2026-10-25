package com.nikhil.sentinelx.desktop.ui.panes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nikhil.sentinelx.desktop.core.format.ChronicleEntity
import com.nikhil.sentinelx.desktop.core.format.pageFilenames
import com.nikhil.sentinelx.desktop.ui.AppState
import com.nikhil.sentinelx.desktop.ui.components.*
import com.nikhil.sentinelx.desktop.ui.theme.*

/**
 * Add / edit a multi-page scanned document.
 *
 * Pages can be added several at a time, which is the real advantage over the phone:
 * scanning a ten-page document there means ten separate camera captures, whereas
 * here it is one multi-select from a folder of scans.
 */
@Composable
fun ChronicleEditor(state: AppState, existing: ChronicleEntity?, onClose: () -> Unit) {
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var year by remember { mutableStateOf(existing?.year ?: "") }
    var authority by remember { mutableStateOf(existing?.authority ?: "") }
    // Immutable list, replaced wholesale on change. Mutating a MutableList in place
    // would not trigger recomposition, so the thumbnails would silently go stale.
    var pages by remember { mutableStateOf<List<String>>(existing?.pageFilenames() ?: emptyList()) }
    var confirmDelete by remember { mutableStateOf(false) }

    // The phone's chronicles table has a UNIQUE index on title.
    val titleClash = remember(title, state.backup.chronicles) {
        title.isNotBlank() && state.backup.chronicles.any {
            it.title.equals(title.trim(), true) && it.id != existing?.id
        }
    }

    fun addPages() {
        val picked = ImagePicker.pick(multiple = true)
        if (picked.isEmpty()) return
        val added = picked.map { state.addImage(it.bytes, it.extension) }
        pages = pages + added
    }

    EditorDialog(
        title = if (existing == null) "New Chronicle" else "Edit Chronicle",
        canSave = title.isNotBlank() && !titleClash,
        onSave = {
            state.upsertChronicle(
                ChronicleEntity(
                    id = existing?.id ?: 0,
                    title = title.trim(),
                    year = year.trim(),
                    authority = authority.trim(),
                    // The phone joins pages with '|', so the same convention has to
                    // be written back or it reads the whole list as one filename.
                    pages = pages.joinToString("|"),
                    frontImageUri = pages.firstOrNull(),
                    timestamp = existing?.timestamp ?: 0L
                )
            )
            onClose()
        },
        onCancel = onClose,
        onDelete = existing?.let { { confirmDelete = true } },
        width = 640
    ) {
        EditorField(title, { title = it }, "Title", placeholder = "Graduation Degree")

        if (titleClash) {
            Text(
                "⚠ A chronicle with this title already exists. The phone keys documents " +
                    "by title, so restoring would overwrite the other one.",
                color = ExpenseRed, fontSize = 13.sp, lineHeight = 18.sp,
                modifier = Modifier.padding(bottom = 10.dp)
            )
        }

        Row {
            Box(Modifier.weight(1f).padding(end = 10.dp)) {
                EditorField(year, { year = it }, "Year", placeholder = "2023")
            }
            Box(Modifier.weight(1.6f)) {
                EditorField(authority, { authority = it }, "Authority", placeholder = "University")
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 10.dp)) {
            Text(
                "PAGES", color = GoldTarnished, fontSize = 10.sp, letterSpacing = 2.sp,
                fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.clip(CircleShape)
                    .border(1.dp, GoldTarnished.copy(0.22f), CircleShape)
                    .padding(horizontal = 7.dp, vertical = 1.dp)
            ) {
                Text(
                    "${pages.size}", color = TextSubtle, fontSize = 10.sp,
                    fontFamily = CinzelFamily, fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                "+ ADD PAGES",
                color = ObsidianVoid, fontSize = 10.sp, letterSpacing = 2.sp,
                fontFamily = CinzelFamily, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(GoldInscription)
                    .border(1.dp, MoltenGold.copy(0.45f), RoundedCornerShape(9.dp))
                    .clickable { addPages() }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        if (pages.isEmpty()) {
            val hover = remember { MutableInteractionSource() }
            val hovered by hover.collectIsHoveredAsState()
            Box(
                Modifier.fillMaxWidth().height(96.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.linearGradient(listOf(ObsidianGlassTop, ObsidianGlassBottom)))
                    .border(1.dp, GoldTarnished.copy(if (hovered) 0.4f else 0.18f), RoundedCornerShape(12.dp))
                    .hoverable(hover)
                    .clickable { addPages() },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("ᛀ", color = if (hovered) GoldTarnished else GoldDark.copy(0.6f), fontSize = 22.sp, fontFamily = CinzelFamily)
                    Spacer(Modifier.height(4.dp))
                    Text("Select one or more scans", color = TextSubtle, fontSize = 14.sp)
                }
            }
        } else {
            LazyRow(Modifier.fillMaxWidth().height(110.dp)) {
                itemsIndexed(pages) { i, name ->
                    Box(Modifier.padding(end = 10.dp).width(78.dp).fillMaxHeight()) {
                        VaultImage(
                            fileName = name,
                            loader = { state.readImage(it) },
                            // The cover wears a gold hairline, so "first page becomes the
                            // cover" is visible before saving.
                            modifier = Modifier.fillMaxSize().then(
                                if (i == 0) Modifier.border(1.dp, GoldTarnished.copy(0.6f), RoundedCornerShape(12.dp))
                                else Modifier
                            ),
                            contentScale = ContentScale.Crop
                        )
                        // Page number, so ordering is obvious before saving.
                        Box(
                            Modifier.align(Alignment.BottomStart).padding(4.dp)
                                .clip(CircleShape).background(ObsidianVoid.copy(0.85f))
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text(
                                "${i + 1}", color = if (i == 0) MoltenGold else GoldIce, fontSize = 9.sp,
                                fontFamily = CinzelFamily, fontWeight = FontWeight.Bold
                            )
                        }
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(4.dp).size(20.dp)
                                .clip(CircleShape).background(ObsidianVoid.copy(0.85f))
                                .border(1.dp, ExpenseRed.copy(0.4f), CircleShape)
                                .clickable {
                                    pages = pages.filterIndexed { idx, _ -> idx != i }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("×", color = ExpenseRed, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "The first page becomes the cover.",
                color = TextSubtle, fontSize = 12.sp
            )
        }
    }

    if (confirmDelete && existing != null) {
        ConfirmDelete(
            itemName = existing.title.ifBlank { "Untitled" },
            onConfirm = { state.deleteChronicle(existing.id); confirmDelete = false; onClose() },
            onDismiss = { confirmDelete = false }
        )
    }
}
