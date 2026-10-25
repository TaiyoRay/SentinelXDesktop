package com.nikhil.sentinelx.desktop.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.nikhil.sentinelx.desktop.ui.theme.*
import java.awt.Cursor

/**
 * The handle a floating panel gives to whatever it is hosting.
 *
 * Null when the same composable is being shown as an ordinary modal dialog, which is
 * what [EditorDialog] falls back to when nobody is hosting panels — so an editor never
 * has to know which of the two it is in.
 */
class PanelScope(
    /** True for the panel on top of the stack. Only that one wears the bright border. */
    val focused: Boolean,
    /** Width in px once the user has resized, or null for the editor's own default. */
    val width: Float?,
    /** Scroll-area height in px once resized, or null for the default capped one. */
    val contentHeight: Float?,
    val onDrag: (Offset) -> Unit,
    /**
     * Called once as a resize starts, carrying the size the panel currently has, so the
     * first pixel of drag continues from where the panel already is instead of snapping.
     */
    val onResizeBegin: (width: Float, contentHeight: Float) -> Unit,
    val onResize: (Offset) -> Unit
)

// Deliberately not `staticCompositionLocalOf`: the scope carries the live resize
// dimensions, and a static local would recompose the whole editor subtree on every
// frame of a drag rather than only the parts that read it.
val LocalPanelScope = compositionLocalOf<PanelScope?> { null }

private val moveCursor = PointerIcon(Cursor(Cursor.MOVE_CURSOR))
private val resizeCursor = PointerIcon(Cursor(Cursor.SE_RESIZE_CURSOR))

private val EditorShape = RoundedCornerShape(20.dp)

// ── Obsidian Court dialog kit ────────────────────────────────────────────────
//
// Every dialog and floating editor in the app is built from these few pieces, so a
// theme change later touches one place: black glass at the tile angle, a gold
// hairline, Cinzel titles in inscription gold, Cinzel actions.

/** Black glass — the same 160° tile glass the Overview tiles use. */
internal val CourtGlass: Brush = Brush.linearGradient(listOf(ObsidianGlassTop, ObsidianGlassBottom))

/** Black glass with a gold hairline, for dialog surfaces. */
internal fun Modifier.courtGlass(shape: Shape = EditorShape, lit: Boolean = true): Modifier =
    this
        .background(CourtGlass, shape)
        .border(1.dp, GoldTarnished.copy(if (lit) 0.30f else 0.12f), shape)

/**
 * A dialog title: Cinzel, inscription gold. [tone] replaces the gold only where the
 * colour carries meaning (a destructive or warning confirmation).
 */
@Composable
internal fun CourtDialogTitle(text: String, tone: Color? = null, fontSize: TextUnit = 15.sp) {
    Text(
        text,
        style = if (tone == null) TextStyle(brush = GoldInscription) else TextStyle(color = tone),
        fontSize = fontSize,
        fontWeight = FontWeight.ExtraBold,
        fontFamily = CinzelFamily,
        letterSpacing = 2.5.sp
    )
}

/** A quiet text action — CANCEL, CLOSE, DENY. Brightens under the pointer. */
@Composable
internal fun CourtTextAction(
    label: String,
    color: Color = TextSubtle,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val wash by animateColorAsState(
        if (hovered && enabled) color.copy(0.10f) else Color.Transparent, tween(140), label = "actionWash"
    )
    Text(
        label,
        color = if (enabled) color else TextMuted,
        fontSize = 12.sp,
        fontFamily = CinzelFamily,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.5.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(wash)
            .hoverable(interaction, enabled)
            .clickable(enabled = enabled, interactionSource = interaction, indication = LocalIndication.current, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp)
    )
}

/**
 * The commit button. Inscription gold with a dark Cinzel label by default; [tone]
 * gives a solid semantic fill instead (red for delete, amber for restore).
 */
@Composable
internal fun CourtPrimaryButton(
    label: String,
    enabled: Boolean = true,
    tone: Color? = null,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .clip(shape)
            .background(
                when {
                    !enabled -> CourtGlass
                    tone != null -> Brush.verticalGradient(listOf(tone, tone.copy(0.82f)))
                    else -> GoldInscription
                }
            )
            .border(
                1.dp,
                when {
                    !enabled -> GoldTarnished.copy(0.14f)
                    tone != null -> tone.copy(0.6f)
                    else -> MoltenGold.copy(0.45f)
                },
                shape
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (enabled) BackgroundVoid else TextMuted,
            fontSize = 12.sp,
            fontFamily = CinzelFamily,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 2.sp
        )
    }
}

/** Field colours shared by every inline text field in a dialog or editor. */
@Composable
internal fun courtFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = GoldTarnished.copy(0.7f),
    unfocusedBorderColor = GoldTarnished.copy(0.18f),
    focusedTextColor = TextParchment,
    unfocusedTextColor = TextParchment,
    cursorColor = MoltenGold,
    focusedContainerColor = ObsidianGlassTop,
    unfocusedContainerColor = ObsidianGlassBottom,
    focusedLabelColor = GoldTarnished,
    unfocusedLabelColor = TextSubtle,
    disabledTextColor = TextMuted,
    disabledBorderColor = GoldTarnished.copy(0.08f),
    disabledContainerColor = ObsidianGlassBottom.copy(0.5f)
)

/** Text style for values typed into a field: Cormorant SemiBold. */
internal val CourtFieldText = TextStyle(fontFamily = CormorantFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)

/**
 * Shared editor chrome, so every add/edit form looks and behaves the same.
 *
 * Save is disabled until [canSave], rather than saving something invalid and
 * complaining afterwards.
 *
 * Renders as a **floating panel** when a [PanelScope] is in scope, and as a modal
 * dialog when there is none. The name is now half a lie, but every editor in the app
 * calls this and the alternative was touching seven files to rename it.
 */
@Composable
fun EditorDialog(
    title: String,
    canSave: Boolean,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onDelete: (() -> Unit)? = null,
    width: Int = 560,
    content: @Composable ColumnScope.() -> Unit
) {
    val panel = LocalPanelScope.current
    if (panel == null) {
        Dialog(onDismissRequest = onCancel) {
            EditorSurface(title, canSave, onSave, onCancel, onDelete, width, null, content)
        }
    } else {
        EditorSurface(title, canSave, onSave, onCancel, onDelete, width, panel, content)
    }
}

@Composable
private fun EditorSurface(
    title: String,
    canSave: Boolean,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onDelete: (() -> Unit)?,
    width: Int,
    panel: PanelScope?,
    content: @Composable ColumnScope.() -> Unit
) {
    val lit = panel == null || panel.focused
    val density = LocalDensity.current

    // Natural sizes, in px, handed to the grip so a resize starts from where the panel
    // already sits. Height is measured rather than assumed because a short form is
    // shorter than the 460dp cap.
    val naturalWidth = with(density) { width.dp.toPx() }
    var naturalContentHeight by remember { mutableStateOf(0f) }

    // The gesture blocks below are keyed on Unit and must never be re-keyed: Compose
    // tears a pointerInput down and rebuilds it whenever its key changes, which cancels
    // any drag in flight. Keying the grip on the measured height did exactly that — the
    // resize changed the height, the height changed the key, and the drag died about a
    // centimetre in. The scope is rebuilt on every recomposition, so it is read through
    // a ref instead of being captured.
    val live = rememberUpdatedState(panel)
    val naturalSize = rememberUpdatedState(naturalWidth to naturalContentHeight)

    // Wrapper so the resize grip can sit on the panel's bottom-right corner.
    Box {
        Column(
            Modifier
                .width(panel?.width?.let { with(density) { it.toDp() } } ?: width.dp)
                // Panels overlap each other and the pane behind them; without a shadow the
                // stack reads as one flat collage rather than as separate sheets.
                .then(if (panel != null) Modifier.shadow(30.dp, EditorShape) else Modifier)
                .clip(EditorShape)
                .background(CourtGlass)
                // The panel with focus wears the molten edge — only ever one, so the
                // sweep says "you are typing here" instead of decorating the stack.
                // The rest keep a quiet hairline.
                .then(
                    if (lit) Modifier.moltenEdge(20.dp, rest = GoldTarnished.copy(0.28f))
                    else Modifier.border(1.dp, GoldTarnished.copy(0.10f), EditorShape)
                )
        ) {
            // ── Title bar — the drag handle ──────────────────────────────────────
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(
                        if (panel == null) Modifier
                        else Modifier
                            .pointerHoverIcon(moveCursor)
                            .pointerInput(Unit) {
                                detectDragGestures { change, drag ->
                                    change.consume()
                                    live.value?.onDrag(drag)
                                }
                            }
                    )
                    .padding(start = 26.dp, end = 12.dp, top = 22.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    title.uppercase(),
                    style = if (lit) TextStyle(brush = GoldInscription) else TextStyle(color = GoldDark),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = CinzelFamily,
                    letterSpacing = 2.5.sp
                )
                if (panel != null) {
                    Spacer(Modifier.weight(1f))
                    val closeHover = remember { MutableInteractionSource() }
                    val hovered by closeHover.collectIsHoveredAsState()
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (hovered) GoldTarnished.copy(0.10f) else Color.Transparent)
                            .hoverable(closeHover)
                            .clickable { onCancel() }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("✕", color = if (hovered) GoldIce else TextMuted, fontSize = 13.sp)
                    }
                }
            }

            if (panel != null) {
                // Fades at both ends, like the pane headers' rule.
                Box(
                    Modifier.fillMaxWidth().height(1.dp).background(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, GoldTarnished.copy(0.24f), Color.Transparent)
                        )
                    )
                )
                Spacer(Modifier.height(16.dp))
            }

            Column(
                Modifier
                    .padding(horizontal = 26.dp)
                    .then(
                        panel?.contentHeight
                            ?.let { Modifier.height(with(density) { it.toDp() }) }
                            ?: Modifier.heightIn(max = 460.dp)
                    )
                    // Only while the panel is still its natural size. Once resized the
                    // height is dictated rather than measured, and feeding it back would
                    // make the grip chase its own output.
                    .onSizeChanged {
                        if (panel?.contentHeight == null) naturalContentHeight = it.height.toFloat()
                    }
                    .verticalScroll(rememberScrollState()),
                content = content
            )

            Row(
                Modifier.fillMaxWidth().padding(start = 22.dp, end = 26.dp, top = 22.dp, bottom = 24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onDelete != null) {
                    CourtTextAction("DELETE", ExpenseRed, onClick = onDelete)
                }
                Spacer(Modifier.weight(1f))
                CourtTextAction("CANCEL", TextSubtle, onClick = onCancel)
                Spacer(Modifier.width(8.dp))
                CourtPrimaryButton("SAVE", enabled = canSave, onClick = onSave)
            }
        }

        if (panel != null) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(22.dp)
                    .pointerHoverIcon(resizeCursor)
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = {
                                val (w, h) = naturalSize.value
                                live.value?.onResizeBegin(w, h)
                            }
                        ) { change, drag ->
                            change.consume()
                            live.value?.onResize(drag)
                        }
                    }
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    // Three stacked ticks, the usual corner-grip idiom.
                    val tint = GoldTarnished.copy(0.4f)
                    repeat(3) { i ->
                        val inset = 3.dp.toPx() + i * 4.dp.toPx()
                        drawLine(
                            color = tint,
                            start = Offset(size.width - inset, size.height - 3.dp.toPx()),
                            end = Offset(size.width - 3.dp.toPx(), size.height - inset),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EditorField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    minLines: Int = 1,
    accent: Color = GoldTarnished,
    enabled: Boolean = true,
    trailing: @Composable (() -> Unit)? = null
) {
    Column(modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Text(
            label.uppercase(),
            color = accent,
            fontSize = 10.sp,
            fontFamily = CinzelFamily,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 2.sp,
            modifier = Modifier.padding(start = 2.dp, bottom = 5.dp)
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            singleLine = singleLine,
            minLines = minLines,
            shape = RoundedCornerShape(11.dp),
            placeholder = { Text(placeholder, color = TextMuted, fontSize = 14.sp) },
            trailingIcon = trailing,
            // Secrets stay monospace: in a serif, l/1/I and O/0 are a guess.
            textStyle = if (holdsSecret(label)) SecretFieldText else CourtFieldText,
            colors = courtFieldColors()
        )
    }
}

private val SecretFieldText = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp)

private fun holdsSecret(label: String): Boolean {
    val l = label.lowercase()
    return "password" in l || "cvv" in l || "pin" in l.split(' ', '/') || "card number" in l || "otp" in l.split(' ', '/')
}

/** Confirms an irreversible delete. Named so the user sees what they are destroying. */
@Composable
fun ConfirmDelete(itemName: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.courtGlass(shape),
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        shape = shape,
        title = { CourtDialogTitle("DELETE?", tone = ExpenseRed) },
        text = {
            Text(
                "\"$itemName\" will be removed from the vault. This cannot be undone.",
                color = TextSubtle,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        },
        confirmButton = {
            CourtPrimaryButton("DELETE", tone = ExpenseRed, onClick = onConfirm)
        },
        dismissButton = {
            CourtTextAction("CANCEL", TextSubtle, onClick = onDismiss)
        }
    )
}

/** Floating add button, bottom-right of a pane. */
@Composable
fun AddButton(onClick: () -> Unit, label: String = "+") {
    val shape = RoundedCornerShape(15.dp)
    Box(
        Modifier
            .hoverTilt(8f)
            .size(50.dp)
            .clip(shape)
            .background(GoldInscription)
            .border(1.dp, MoltenGold.copy(0.45f), shape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = BackgroundVoid, fontSize = 22.sp, fontFamily = CinzelFamily, fontWeight = FontWeight.ExtraBold)
    }
}
