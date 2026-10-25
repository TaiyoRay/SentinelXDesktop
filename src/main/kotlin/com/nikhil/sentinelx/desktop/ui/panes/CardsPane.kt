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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nikhil.sentinelx.desktop.core.format.ArtifactEntity
import com.nikhil.sentinelx.desktop.ui.AppState
import com.nikhil.sentinelx.desktop.ui.PanelRequest
import com.nikhil.sentinelx.desktop.ui.Section
import com.nikhil.sentinelx.desktop.ui.components.*
import com.nikhil.sentinelx.desktop.ui.theme.*

/**
 * Cards and identity documents.
 *
 * The phone shows one card at a time as a holographic stack, which suits a small
 * screen. Here the scans are large enough to actually read, and both sides sit
 * side by side — the main practical reason to open this on a desktop at all.
 */
@Composable
fun CardsPane(state: AppState) {
    var query by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf<Int?>(null) }

    val artifacts = state.backup.artifacts
    val filtered = remember(artifacts, query) {
        if (query.isBlank()) artifacts
        else artifacts.filter { a ->
            listOf(a.type, a.label1, a.label2, a.label3, a.label4.orEmpty(), a.label5.orEmpty())
                .any { it.contains(query, true) }
        }
    }.sortedWith(compareBy({ it.type }, { it.label1.lowercase() }))

    val selected = filtered.firstOrNull { it.id == selectedId }
        ?: filtered.firstOrNull().also { selectedId = it?.id }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        PaneHeader("Cards", "${artifacts.size} artifacts") { TransferActions(state, Section.CARDS) }

        Row(Modifier.fillMaxSize()) {
            Column(
                Modifier.width(320.dp).fillMaxHeight()
                    .listColumn()
                    .padding(horizontal = 18.dp)
            ) {
                SearchField(query, { query = it }, "Search name, number or type")
                Spacer(Modifier.height(12.dp))

                if (filtered.isEmpty()) {
                    EmptyState(
                        "ᚠ",
                        if (artifacts.isEmpty()) "NO ARTIFACTS" else "NO MATCHES",
                        if (artifacts.isEmpty()) "Import a Migration Seal to begin" else "Try a different search"
                    )
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(filtered, key = { it.id }) { artifact ->
                            ArtifactRow(artifact, artifact.id == selectedId) { selectedId = artifact.id }
                        }
                        item { Spacer(Modifier.height(20.dp)) }
                    }
                }
            }

            Box(Modifier.weight(1f).fillMaxHeight()) {
                if (selected == null) EmptyState("ᚠ", "NOTHING SELECTED", "Choose an artifact")
                else ArtifactDetail(selected, state) { state.panels.open(PanelRequest.Card(selected)) }
            }
        }
    }

        Box(Modifier.align(Alignment.BottomEnd).padding(28.dp)) {
            AddButton(onClick = { state.panels.open(PanelRequest.Card(null)) })
        }
    }
}

/** Field captions per document type, mirroring the phone's idRunes map. */
private fun labelsFor(type: String): List<String> = when (type.uppercase()) {
    "BANK" -> listOf("BANK NAME", "CARD NUMBER", "HOLDER NAME", "EXPIRY", "", "")
    "AADHAR" -> listOf("FULL NAME", "AADHAR NUMBER", "DATE OF BIRTH", "", "", "")
    "PAN" -> listOf("FULL NAME", "PAN NUMBER", "FATHER'S NAME", "DATE OF BIRTH", "", "")
    "PASSPORT" -> listOf("FULL NAME", "PASSPORT NO.", "NATIONALITY", "DATE OF BIRTH", "EXPIRY DATE", "PLACE OF ISSUE")
    "DRIVING LICENCE" -> listOf("FULL NAME", "LICENSE NO.", "VALIDITY", "DATE OF BIRTH", "VEHICLE CLASS", "BLOOD GROUP")
    "VOTER ID" -> listOf("FULL NAME", "EPIC NUMBER", "GENDER", "DATE OF BIRTH", "ASSEMBLY", "CONSTITUENCY")
    "HEALTH CARD" -> listOf("FULL NAME", "ABHA NUMBER", "DATE OF BIRTH", "", "", "")
    "RC" -> listOf("OWNER NAME", "REGISTRATION NO.", "VEHICLE (MAKER & MODEL)", "REGISTRATION DATE", "VALID UPTO", "CHASSIS NO.")
    else -> listOf("FIELD 1", "FIELD 2", "FIELD 3", "FIELD 4", "FIELD 5", "FIELD 6")
}

private fun accentForType(type: String): Color = when (type.uppercase()) {
    "BANK" -> GoldTarnished
    "PASSPORT" -> CyanGlow
    "AADHAR" -> IncomeGreen
    "PAN" -> AmberWarn
    "DRIVING LICENCE" -> PurpleMystic
    "VOTER ID" -> CyanSoft
    "RC" -> CyanElectric
    else -> GoldBright
}

/**
 * The number as the card face shows it — the phone deck's mask, last four only.
 * Display only: the field grid below still carries the full value and its copy button.
 */
private fun maskedNumber(raw: String): String {
    val digits = raw.replace(" ", "")
    return when {
        digits.isEmpty() -> "•••• ••••"
        digits.length > 4 -> "•••• •••• •••• ${digits.takeLast(4)}"
        else -> "•••• $digits"
    }
}

@Composable
private fun ArtifactRow(artifact: ArtifactEntity, selected: Boolean, onClick: () -> Unit) {
    val accent = accentForType(artifact.type)
    val tail = remember(artifact.label2) {
        artifact.label2.replace(" ", "").takeIf { it.length > 4 }?.let { "•• ${it.takeLast(4)}" }
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp)
            .courtRow(selected)
            .clickable { onClick() }
            .padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MiniCard(accent, isBank = artifact.type.equals("BANK", true))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                artifact.label1.ifBlank { "Untitled" },
                color = if (selected) MoltenGold else TextParchment,
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    artifact.type, color = TextSubtle, fontSize = 10.sp, letterSpacing = 1.5.sp,
                    fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (tail != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(tail, color = TextMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
                }
            }
        }
    }
}

/** The row's icon: a tiny card in the type's accent, with a chip if it is a bank card. */
@Composable
private fun MiniCard(accent: Color, isBank: Boolean) {
    val shape = RoundedCornerShape(5.dp)
    Box(
        Modifier.size(width = 40.dp, height = 27.dp)
            .clip(shape)
            .background(Brush.linearGradient(listOf(accent.copy(0.24f), accent.copy(0.04f))))
            .border(1.dp, accent.copy(0.42f), shape)
    ) {
        if (isBank) {
            Box(
                Modifier.align(Alignment.CenterStart).padding(start = 6.dp)
                    .size(width = 9.dp, height = 7.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Brush.linearGradient(listOf(MoltenGold, GoldDark)))
            )
        } else {
            Box(
                Modifier.align(Alignment.CenterStart).padding(start = 6.dp)
                    .size(9.dp).clip(CircleShape)
                    .border(1.dp, accent.copy(0.7f), CircleShape)
            )
        }
        Box(
            Modifier.align(Alignment.BottomEnd).padding(end = 5.dp, bottom = 6.dp)
                .size(width = 16.dp, height = 2.dp)
                .background(accent.copy(0.45f))
        )
    }
}

@Composable
private fun ArtifactDetail(artifact: ArtifactEntity, state: AppState, onEdit: () -> Unit) {
    var revealed by remember(artifact.id) { mutableStateOf(false) }
    val accent = accentForType(artifact.type)
    val captions = labelsFor(artifact.type)
    val values = listOf(
        artifact.label1, artifact.label2, artifact.label3,
        artifact.label4.orEmpty(), artifact.label5.orEmpty(), artifact.label6.orEmpty()
    )
    val populated = captions.zip(values).filter { (caption, value) ->
        caption.isNotBlank() && value.isNotBlank()
    }
    val hasScans = !artifact.frontImageUri.isNullOrBlank() || !artifact.backImageUri.isNullOrBlank()

    // Padding inside the scroll, so the card's hover lift is never clipped at the top.
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp)) {
        // ── Hero: the holographic card beside its heading ────────────────────
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= 560.dp) {
                Row(Modifier.fillMaxWidth()) {
                    HoloCard(artifact, accent, Modifier.size(width = 340.dp, height = 214.dp))
                    Spacer(Modifier.width(24.dp))
                    ArtifactHeading(
                        artifact, accent, populated.size, hasScans, onEdit,
                        Modifier.weight(1f).height(214.dp)
                    )
                }
            } else {
                Column(Modifier.fillMaxWidth()) {
                    ArtifactHeading(artifact, accent, populated.size, hasScans, onEdit, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(18.dp))
                    HoloCard(artifact, accent, Modifier.fillMaxWidth().aspectRatio(1.586f))
                }
            }
        }

        Spacer(Modifier.height(28.dp))

        // Both scans side by side — the phone can only show one at a time.
        if (hasScans) {
            SectionRule("SCANS")
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().height(210.dp)) {
                VaultImage(
                    fileName = artifact.frontImageUri,
                    loader = { state.readImage(it) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentScale = ContentScale.Fit
                )
                Spacer(Modifier.width(14.dp))
                VaultImage(
                    fileName = artifact.backImageUri,
                    loader = { state.readImage(it) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentScale = ContentScale.Fit
                )
            }
            Spacer(Modifier.height(26.dp))
        }

        // Two columns of fields — a wide window would otherwise waste half its width.
        if (populated.isNotEmpty()) {
            SectionRule("DETAILS")
            Spacer(Modifier.height(12.dp))
        }
        populated.chunked(2).forEachIndexed { row, pair ->
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                pair.forEachIndexed { col, (caption, value) ->
                    Box(Modifier.weight(1f).padding(end = 12.dp)) {
                        DetailField(caption, value, accent, edgeOffset = (row * 2 + col) * 0.23f)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        if (artifact.secret.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Box(Modifier.padding(end = 12.dp)) {
                GemCard(accent = ExpenseRed, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "SECRET · CVV / PIN",
                        color = ExpenseRed,
                        fontSize = 10.sp,
                        letterSpacing = 2.sp,
                        fontFamily = CinzelFamily,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (revealed) artifact.secret else "•".repeat(artifact.secret.length.coerceAtMost(12)),
                            color = if (revealed) GoldIce else TextParchment,
                            fontSize = 17.sp,
                            letterSpacing = 2.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { revealed = !revealed }) {
                            Icon(
                                if (revealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (revealed) "Hide" else "Reveal",
                                tint = TextSubtle,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        CopyButton(artifact.secret, "secret", ExpenseRed)
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

/** Title, type and the edit action, standing beside the card. */
@Composable
private fun ArtifactHeading(
    artifact: ArtifactEntity,
    accent: Color,
    fieldCount: Int,
    hasScans: Boolean,
    onEdit: () -> Unit,
    modifier: Modifier
) {
    Column(modifier) {
        Text(
            artifact.type.uppercase(),
            color = TextSubtle, fontSize = 10.sp, letterSpacing = 3.sp,
            fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            artifact.label1.ifBlank { "Untitled" },
            style = TextStyle(brush = GoldInscription),
            fontSize = 26.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = CinzelFamily,
            letterSpacing = 1.sp,
            lineHeight = 31.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(artifact.type.uppercase(), accent)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            buildList {
                add("$fieldCount field${if (fieldCount == 1) "" else "s"}")
                if (hasScans) add("scanned")
                if (artifact.secret.isNotBlank()) add("secret sealed")
            }.joinToString(" · "),
            color = TextSubtle, fontSize = 13.sp
        )
        Spacer(Modifier.height(14.dp))
        Spacer(Modifier.weight(1f))
        GhostButton("EDIT", onEdit)
    }
}

/**
 * The phone's holographic card, desktop edition: black glass lit from one corner in
 * the type's accent, a foil sheen crossing it on the shared clock, a glare that
 * follows the pointer, the molten edge, and the tilt toward the pointer. The number
 * on its face is masked, as on the phone's deck.
 */
@Composable
private fun HoloCard(artifact: ArtifactEntity, accent: Color, modifier: Modifier) {
    val isBank = artifact.type.equals("BANK", true)
    val reduce = rememberReduceMotion()
    val sheen = rememberClockPhase(6_000, frozen = reduce)
    val shape = RoundedCornerShape(18.dp)
    var pointer by remember { mutableStateOf(Offset.Zero) }
    var over by remember { mutableStateOf(false) }
    val glare by animateFloatAsState(if (over) 1f else 0f, spring(dampingRatio = 1f, stiffness = 300f), label = "glare")

    Box(
        modifier
            .hoverTilt(7f)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        val p = e.changes.firstOrNull()?.position ?: continue
                        when (e.type) {
                            PointerEventType.Enter, PointerEventType.Move -> { pointer = p; over = true }
                            PointerEventType.Exit -> over = false
                        }
                    }
                }
            }
            .clip(shape)
            .background(Brush.linearGradient(listOf(ObsidianGlassTop, ObsidianGlassBottom)))
            .drawBehind {
                // Accent light from the top-left, a cool counter-light bottom-right.
                drawRect(
                    Brush.radialGradient(
                        listOf(accent.copy(0.22f), Color.Transparent),
                        center = Offset(size.width * 0.12f, size.height * 0.05f),
                        radius = size.maxDimension * 0.75f
                    )
                )
                drawRect(
                    Brush.radialGradient(
                        listOf(CyanGlow.copy(0.08f), Color.Transparent),
                        center = Offset(size.width * 0.95f, size.height),
                        radius = size.maxDimension * 0.6f
                    )
                )
                // Foil sheen, one diagonal band crossing on the shared clock.
                val x = sheen.value * size.width * 2.4f - size.width * 0.7f
                drawRect(
                    Brush.linearGradient(
                        listOf(
                            Color.Transparent, GoldIce.copy(0.04f), GoldIce.copy(0.09f),
                            GoldIce.copy(0.04f), Color.Transparent
                        ),
                        start = Offset(x, 0f),
                        end = Offset(x + size.width * 0.45f, size.height)
                    )
                )
                // Glare under the pointer.
                if (glare > 0f) {
                    val r = size.minDimension * 0.9f
                    drawCircle(
                        Brush.radialGradient(
                            listOf(GoldIce.copy(0.13f * glare), Color.Transparent),
                            center = pointer, radius = r
                        ),
                        radius = r, center = pointer
                    )
                }
                // Top highlight, the edge of the glass catching the light.
                drawLine(
                    Brush.horizontalGradient(listOf(Color.Transparent, GoldIce.copy(0.2f), Color.Transparent)),
                    Offset(0f, 1.dp.toPx()), Offset(size.width, 1.dp.toPx()), 1.dp.toPx()
                )
            }
            .moltenEdge(18.dp, rest = accent.copy(0.22f))
    ) {
        Text(
            "ᚠ",
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 34.dp),
            color = GoldTarnished.copy(0.08f),
            fontSize = 78.sp,
            fontFamily = CinzelFamily
        )
        Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 20.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (isBank) artifact.label1.uppercase() else artifact.type.uppercase(),
                    color = GoldIce, fontSize = 13.sp, letterSpacing = 2.sp,
                    fontFamily = CinzelFamily, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.size(6.dp)
                        .drawBehind { drawCircle(CyanGlow.copy(0.25f), radius = size.minDimension * 1.4f) }
                        .clip(CircleShape).background(CyanGlow.copy(0.8f))
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "SECURED", color = CyanGlow.copy(0.7f), fontSize = 9.sp, letterSpacing = 2.sp,
                    fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(16.dp))
            if (isBank) {
                // The chip.
                Box(
                    Modifier.size(width = 40.dp, height = 30.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Brush.linearGradient(listOf(MoltenGold, GoldTarnished, GoldDark)))
                        .drawBehind {
                            val c = GoldDark.copy(0.55f)
                            val w = 1.dp.toPx()
                            drawLine(c, Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), w)
                            drawLine(c, Offset(0f, size.height * 2 / 3f), Offset(size.width, size.height * 2 / 3f), w)
                            drawLine(c, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), w)
                        }
                )
            } else {
                // A seal where the chip would be.
                Box(
                    Modifier.size(32.dp).clip(CircleShape)
                        .background(Brush.radialGradient(listOf(accent.copy(0.28f), accent.copy(0.04f))))
                        .border(1.dp, accent.copy(0.55f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        artifact.type.take(1).uppercase(), color = accent, fontSize = 14.sp,
                        fontFamily = CinzelFamily, fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Text(
                maskedNumber(artifact.label2),
                color = TextParchment,
                fontSize = 19.sp,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 3.sp,
                maxLines = 1
            )
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    CardCaption(if (isBank) "CARDHOLDER" else "IDENTITY")
                    Text(
                        (if (isBank) artifact.label3 else artifact.label1).ifBlank { "—" }.uppercase(),
                        color = TextParchment, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.End) {
                    if (isBank) {
                        CardCaption("EXPIRES")
                        Text("••/••", color = TextSubtle, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                    } else {
                        CardCaption("STATUS")
                        Text(
                            "ENCRYPTED", color = CyanGlow.copy(0.7f), fontSize = 10.sp, letterSpacing = 1.5.sp,
                            fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CardCaption(text: String) {
    Text(
        text, color = TextSubtle.copy(0.7f), fontSize = 8.sp, letterSpacing = 1.5.sp,
        fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
    )
}

/** Eyebrow with a rule fading out after it. */
@Composable
private fun SectionRule(label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label, color = TextSubtle, fontSize = 10.sp, letterSpacing = 3.sp,
            fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier.weight(1f).height(1.dp)
                .background(Brush.horizontalGradient(listOf(GoldTarnished.copy(0.28f), Color.Transparent)))
        )
    }
}

/**
 * One captioned value. Static glass with an accent hairline at rest; the molten edge
 * runs only on the tile under the pointer, so a full grid never sweeps at once.
 */
@Composable
private fun DetailField(caption: String, value: String, accent: Color, edgeOffset: Float) {
    val shape = RoundedCornerShape(14.dp)
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Column(
        Modifier.fillMaxWidth()
            .hoverable(hover)
            .clip(shape)
            .background(Brush.linearGradient(listOf(ObsidianGlassTop, ObsidianGlassBottom)))
            .then(
                if (hovered) Modifier.moltenEdge(14.dp, rest = accent.copy(0.24f), offset = edgeOffset)
                else Modifier.border(1.dp, accent.copy(0.14f), shape)
            )
            .padding(start = 16.dp, end = 14.dp, top = 13.dp, bottom = 13.dp)
    ) {
        Text(
            caption, color = TextSubtle, fontSize = 10.sp, letterSpacing = 2.sp,
            fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(value, color = TextParchment, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            CopyButton(value, caption.lowercase(), accent)
        }
    }
}

// ── Obsidian Court pieces local to this pane ────────────────────────────────────
// Mirrored privately in LoginsPane / ChroniclesPane while the panes are restyled in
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
