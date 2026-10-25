package com.nikhil.sentinelx.desktop.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nikhil.sentinelx.desktop.ui.AppState
import com.nikhil.sentinelx.desktop.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val stamp = SimpleDateFormat("d MMM, HH:mm:ss", Locale.getDefault())

/**
 * Version history — the undo mechanism.
 *
 * Built on the snapshots the store already writes before every save, rather than a
 * parallel recycle bin. One mechanism covers an accidental delete, a bad edit, and a
 * botched import alike; a bin would only cover the first. Snapshots are metadata
 * only (tens of KB), so keeping twenty costs nothing.
 *
 * Each entry shows what it contains, so you can tell which one you want without
 * restoring it first — "12 logins, 6 cards" is far more useful than a bare time.
 */
@Composable
fun HistoryDialog(state: AppState, onClose: () -> Unit) {
    val versions = remember { state.history() }
    var selected by remember { mutableStateOf<Long?>(null) }
    var confirming by remember { mutableStateOf(false) }
    val current = state.backup

    val shape = RoundedCornerShape(20.dp)
    AlertDialog(
        onDismissRequest = onClose,
        modifier = Modifier.courtGlass(shape),
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        shape = shape,
        title = { CourtDialogTitle("VERSION HISTORY") },
        text = {
            Column(Modifier.width(460.dp)) {
                Text(
                    "A snapshot is taken before every change. Restoring one is itself " +
                        "recorded, so this is always reversible.",
                    color = TextSubtle, fontSize = 13.sp, lineHeight = 18.sp
                )
                Spacer(Modifier.height(14.dp))

                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CyanGlowDim)
                        .border(1.dp, CyanGlow.copy(0.18f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "NOW", color = CyanGlow, fontSize = 11.sp, fontFamily = CinzelFamily,
                        fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
                        modifier = Modifier.width(132.dp)
                    )
                    Text(summarise(current), color = TextSubtle, fontSize = 13.sp)
                }

                Spacer(Modifier.height(8.dp))

                if (versions.isEmpty()) {
                    Text("No snapshots yet.", color = TextMuted, fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 14.dp))
                } else {
                    LazyColumn(Modifier.heightIn(max = 280.dp)) {
                        items(versions) { ts ->
                            val on = selected == ts
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 2.dp)
                                    .height(IntrinsicSize.Min)
                                    .clip(RoundedCornerShape(9.dp))
                                    .rowSurface(on)
                                    .clickable { selected = ts },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Selected = gold wash (rowSurface) + the 3 dp molten rail.
                                Box(
                                    Modifier.width(3.dp).fillMaxHeight().padding(vertical = 7.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(
                                            if (on) Brush.verticalGradient(listOf(MoltenGold, GoldDark))
                                            else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                                        )
                                )
                                Text(
                                    stamp.format(Date(ts)),
                                    color = if (on) MoltenGold else TextParchment,
                                    fontSize = 11.sp,
                                    fontFamily = CinzelFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.5.sp,
                                    modifier = Modifier.padding(start = 9.dp, top = 9.dp, bottom = 9.dp).width(120.dp)
                                )
                                // Loading each snapshot to summarise it costs an
                                // Argon2-free AES decrypt of a few KB — cheap enough
                                // to be worth the clarity.
                                val preview = remember(ts) { state.previewVersion(ts) }
                                Text(
                                    preview?.let { summarise(it) } ?: "unreadable",
                                    color = if (on) GoldIce else TextSubtle, fontSize = 13.sp,
                                    modifier = Modifier.padding(end = 12.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            CourtTextAction(
                "RESTORE",
                AmberWarn,
                enabled = selected != null,
                onClick = { confirming = true }
            )
        },
        dismissButton = {
            CourtTextAction("CLOSE", TextSubtle, onClick = onClose)
        }
    )

    if (confirming && selected != null) {
        val confirmShape = RoundedCornerShape(18.dp)
        AlertDialog(
            onDismissRequest = { confirming = false },
            modifier = Modifier.courtGlass(confirmShape),
            containerColor = Color.Transparent,
            tonalElevation = 0.dp,
            shape = confirmShape,
            title = { CourtDialogTitle("RESTORE SNAPSHOT?", tone = AmberWarn) },
            text = {
                Text(
                    "The vault will be replaced with its state at " +
                        "${stamp.format(Date(selected!!))}. The current state is snapshotted " +
                        "first, so you can come back.",
                    color = TextSubtle, fontSize = 14.sp, lineHeight = 20.sp
                )
            },
            confirmButton = {
                CourtPrimaryButton(
                    "RESTORE",
                    tone = AmberWarn,
                    onClick = { state.restoreVersion(selected!!); confirming = false; onClose() }
                )
            },
            dismissButton = {
                CourtTextAction("CANCEL", TextSubtle, onClick = { confirming = false })
            }
        )
    }
}

private fun summarise(b: com.nikhil.sentinelx.desktop.core.format.MasterBackup): String =
    listOfNotNull(
        b.logins.size.takeIf { it > 0 }?.let { "$it logins" },
        b.artifacts.size.takeIf { it > 0 }?.let { "$it cards" },
        b.prophecies.size.takeIf { it > 0 }?.let { "$it notes" },
        b.chronicles.size.takeIf { it > 0 }?.let { "$it docs" },
        b.ledger.size.takeIf { it > 0 }?.let { "$it tx" }
    ).joinToString(", ").ifBlank { "empty" }
