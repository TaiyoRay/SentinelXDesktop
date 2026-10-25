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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nikhil.sentinelx.desktop.core.audit.AuditFinding
import com.nikhil.sentinelx.desktop.core.audit.PasswordAudit
import com.nikhil.sentinelx.desktop.core.audit.Strength
import com.nikhil.sentinelx.desktop.core.format.LoginEntity
import com.nikhil.sentinelx.desktop.ui.AppState
import com.nikhil.sentinelx.desktop.ui.PanelRequest
import com.nikhil.sentinelx.desktop.ui.Section
import com.nikhil.sentinelx.desktop.ui.components.*
import com.nikhil.sentinelx.desktop.ui.theme.*

/**
 * Logins, grouped by site — matching the phone, where `groupedLogins` is
 * `groupBy { it.siteName }` and the detail screen receives every entry for a site.
 *
 * A flat list was wrong: four Google accounts took four rows and read as four
 * unrelated services. Grouping also makes the desktop layout pay off properly — the
 * phone needs two screens to go site → accounts, whereas here the site list stays on
 * the left while every account for the selected site is stacked on the right.
 */
@Composable
fun LoginsPane(state: AppState) {
    var query by remember { mutableStateOf("") }
    var selectedSite by remember { mutableStateOf<String?>(null) }

    val logins = state.backup.logins
    val findings = remember(logins) { PasswordAudit.run(logins).associateBy { it.login.id } }

    // A site matches if its NAME matches, or if any of its usernames do — otherwise
    // searching for an email address would hide the very site that holds it.
    val grouped: List<Pair<String, List<LoginEntity>>> = remember(logins, query, state.favourites) {
        logins.groupBy { it.siteName }
            .filter { (site, entries) ->
                query.isBlank() ||
                    site.contains(query, true) ||
                    entries.any { it.username.contains(query, true) }
            }
            .toList()
            .sortedWith(
                compareByDescending<Pair<String, List<LoginEntity>>> {
                    state.isFavourite(state.favouriteKey("login", it.first))
                }.thenBy { it.first.lowercase() }
            )
    }

    val selected = grouped.firstOrNull { it.first == selectedSite }
        ?: grouped.firstOrNull().also { selectedSite = it?.first }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            PaneHeader(
                title = "Logins",
                subtitle = "${logins.size} records across ${logins.map { it.siteName }.distinct().size} sites"
            ) {
                val score = remember(logins) { PasswordAudit.score(logins) }
                if (logins.isNotEmpty()) {
                    Pill(
                        "HEALTH $score%",
                        when {
                            score >= 85 -> IncomeGreen
                            score >= 60 -> AmberWarn
                            else -> ExpenseRed
                        }
                    )
                }
                TransferActions(state, Section.LOGINS)
            }

            Row(Modifier.fillMaxSize()) {
                // ── Site list ─────────────────────────────────────────────────
                Column(
                    Modifier.width(320.dp).fillMaxHeight()
                        .listColumn()
                        .padding(horizontal = 18.dp)
                ) {
                    SearchField(query, { query = it }, "Search site or username")
                    Spacer(Modifier.height(12.dp))

                    if (grouped.isEmpty()) {
                        EmptyState(
                            "ᛗ",
                            if (logins.isEmpty()) "NO LOGINS" else "NO MATCHES",
                            if (logins.isEmpty()) "Import a Migration Seal to begin" else "Try a different search"
                        )
                    } else {
                        LazyColumn(Modifier.fillMaxSize()) {
                            items(grouped, key = { it.first }) { (site, entries) ->
                                val favKey = state.favouriteKey("login", site)
                                SiteRow(
                                    site = site,
                                    entries = entries,
                                    selected = site == selectedSite,
                                    flagged = entries.any { findings[it.id] != null },
                                    favourite = state.isFavourite(favKey),
                                    onToggleFavourite = { state.toggleFavourite(favKey) },
                                    onClick = { selectedSite = site }
                                )
                            }
                            item { Spacer(Modifier.height(20.dp)) }
                        }
                    }
                }

                // ── Every account for the selected site ───────────────────────
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    if (selected == null) {
                        EmptyState("ᛗ", "NOTHING SELECTED", "Choose a site from the list")
                    } else {
                        SiteDetail(
                            site = selected.first,
                            entries = selected.second,
                            findings = findings,
                            onEdit = { state.panels.open(PanelRequest.Login(it)) },
                            onAddAnother = {
                                state.panels.open(PanelRequest.Login(null, selected.first))
                            }
                        )
                    }
                }
            }
        }

        Box(Modifier.align(Alignment.BottomEnd).padding(28.dp)) {
            AddButton(onClick = { state.panels.open(PanelRequest.Login(null)) })
        }
    }
}

@Composable
private fun SiteRow(
    site: String,
    entries: List<LoginEntity>,
    selected: Boolean,
    flagged: Boolean,
    favourite: Boolean,
    onToggleFavourite: () -> Unit,
    onClick: () -> Unit
) {
    val accent = accentFor(site)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp)
            .courtRow(selected)
            .clickable { onClick() }
            .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(34.dp).clip(CircleShape)
                .background(accent.copy(0.12f))
                .border(1.dp, accent.copy(0.35f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                site.take(1).uppercase(),
                color = accent, fontSize = 15.sp,
                fontWeight = FontWeight.Bold, fontFamily = CinzelFamily
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                site,
                color = if (selected) MoltenGold else TextParchment,
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                // One account shows its username; several show a count, since
                // listing them all would overflow the row anyway.
                if (entries.size == 1) entries.first().username else "${entries.size} accounts",
                color = TextSubtle, fontSize = 12.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (entries.size > 1) {
            Box(
                Modifier.clip(CircleShape).background(accent.copy(0.12f))
                    .border(1.dp, accent.copy(0.3f), CircleShape)
                    .padding(horizontal = 7.dp, vertical = 1.dp)
            ) {
                Text(
                    "${entries.size}", color = accent, fontSize = 10.sp,
                    fontFamily = CinzelFamily, fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.width(6.dp))
        }
        if (flagged) {
            Box(
                Modifier.size(6.dp)
                    .drawBehind { drawCircle(AmberWarn.copy(0.25f), radius = size.minDimension * 1.3f) }
                    .clip(CircleShape).background(AmberWarn)
            )
            Spacer(Modifier.width(4.dp))
        }
        Box(
            Modifier.size(24.dp).clip(CircleShape).clickable { onToggleFavourite() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (favourite) "★" else "☆",
                color = if (favourite) MoltenGold else TextMuted.copy(0.6f),
                fontSize = 13.sp
            )
        }
    }
}

@Composable
private fun SiteDetail(
    site: String,
    entries: List<LoginEntity>,
    findings: Map<Int, AuditFinding>,
    onEdit: (LoginEntity) -> Unit,
    onAddAnother: () -> Unit
) {
    val accent = accentFor(site)

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
        item {
            Spacer(Modifier.height(22.dp))
            Box(Modifier.fillMaxWidth()) {
                // The section's rune, engraved faintly behind the heading.
                Text(
                    "ᛗ",
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 150.dp),
                    color = GoldTarnished.copy(0.07f),
                    fontSize = 84.sp,
                    fontFamily = CinzelFamily
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(56.dp).clip(CircleShape)
                            .background(
                                Brush.radialGradient(listOf(accent.copy(0.24f), accent.copy(0.05f)))
                            )
                            .border(1.dp, accent.copy(0.45f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            site.take(1).uppercase(),
                            color = accent, fontSize = 24.sp,
                            fontWeight = FontWeight.Bold, fontFamily = CinzelFamily
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            site,
                            style = TextStyle(brush = GoldInscription),
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = CinzelFamily,
                            letterSpacing = 1.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${entries.size} ACCOUNT${if (entries.size == 1) "" else "S"}",
                            color = TextSubtle, fontSize = 10.sp, letterSpacing = 3.sp,
                            fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    InscriptionButton("+ ADD ACCOUNT", onAddAnother)
                }
            }
            Spacer(Modifier.height(22.dp))
        }

        // Every account for this site, stacked. The phone needs a second screen to
        // reach these; here they are all visible at once.
        items(entries, key = { it.id }) { login ->
            AccountCard(
                login = login,
                accent = accent,
                sharedWith = findings[login.id]?.sharedWith.orEmpty(),
                onEdit = { onEdit(login) }
            )
            Spacer(Modifier.height(14.dp))
        }

        item { Spacer(Modifier.height(28.dp)) }
    }
}

@Composable
private fun AccountCard(
    login: LoginEntity,
    accent: Color,
    sharedWith: List<String>,
    onEdit: () -> Unit
) {
    var revealed by remember(login.id) { mutableStateOf(false) }
    val strength = remember(login.password) { Strength.of(login.password) }

    GemCard(accent = accent, modifier = Modifier.fillMaxWidth().hoverTilt(2f)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                FieldCaption("USERNAME")
                Spacer(Modifier.height(4.dp))
                Text(
                    login.username.ifBlank { "—" },
                    color = TextParchment, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            if (login.username.isNotBlank()) CopyButton(login.username, "username", accent)
            Spacer(Modifier.width(10.dp))
            GhostButton("EDIT", onEdit)
        }

        Spacer(Modifier.height(14.dp))
        Box(
            Modifier.fillMaxWidth().height(1.dp).background(
                Brush.horizontalGradient(listOf(GoldTarnished.copy(0.2f), GoldTarnished.copy(0.05f), Color.Transparent))
            )
        )
        Spacer(Modifier.height(14.dp))

        if (login.isOtpOnly) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pill("OTP LOGIN", CyanGlow)
                Spacer(Modifier.width(10.dp))
                Text(
                    "Signs in with a one-time code — no password stored.",
                    color = TextSubtle, fontSize = 13.sp
                )
            }
        } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FieldCaption("PASSWORD")
            Spacer(Modifier.weight(1f))
            StrengthBars(strength)
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (revealed) login.password else "•".repeat(login.password.length.coerceAtMost(18)),
                color = if (revealed) GoldIce else TextParchment, fontSize = 16.sp,
                letterSpacing = 1.sp,
                fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { revealed = !revealed }) {
                Icon(
                    if (revealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = if (revealed) "Hide" else "Reveal",
                    tint = TextSubtle, modifier = Modifier.size(16.dp)
                )
            }
            CopyButton(login.password, "password", CyanGlow)
        }
        }

        if (sharedWith.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ExpenseRed.copy(0.07f))
                    .border(1.dp, ExpenseRed.copy(0.25f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                Text(
                    "⚠ Reused — also on ${sharedWith.joinToString(", ")}. A breach at any one " +
                        "of them exposes all of them.",
                    color = ExpenseRed, fontSize = 13.sp, lineHeight = 18.sp
                )
            }
        }
    }
}

@Composable
private fun StrengthBars(strength: Strength) {
    val color = when (strength) {
        Strength.NONE -> TextMuted
        Strength.WEAK -> ExpenseRed
        Strength.FAIR -> AmberWarn
        Strength.STRONG -> GoldTarnished
        Strength.FORTRESS -> IncomeGreen
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        repeat(4) { i ->
            Box(
                Modifier.padding(end = 3.dp).width(16.dp).height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (i < strength.bars) color else GoldDim.copy(0.6f))
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(
            strength.label, color = color, fontSize = 10.sp, letterSpacing = 1.5.sp,
            fontFamily = CinzelFamily, fontWeight = FontWeight.Bold
        )
    }
}

// ── Obsidian Court pieces local to this pane ────────────────────────────────────
// Mirrored privately in CardsPane / ChroniclesPane while the panes are restyled in
// parallel; candidates for Common.kt once that settles.

/** Section-label caption: Cinzel, spaced, subtle. */
@Composable
private fun FieldCaption(text: String) {
    Text(
        text, color = TextSubtle, fontSize = 10.sp, letterSpacing = 2.sp,
        fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
    )
}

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

/** Inline primary action: inscription-gold fill, Cinzel label. */
@Composable
private fun InscriptionButton(label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier.clip(shape)
            .background(GoldInscription)
            .border(1.dp, GoldIce.copy(0.3f), shape)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            label, color = ObsidianVoid, fontSize = 10.sp, letterSpacing = 2.sp,
            fontFamily = CinzelFamily, fontWeight = FontWeight.ExtraBold
        )
    }
}
