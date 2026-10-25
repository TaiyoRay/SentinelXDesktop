package com.nikhil.sentinelx.desktop.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

// ═════════════════════════════════════════════════════════════════════════════
//  OBSIDIAN COURT — the shared visual primitives, desktop edition.
//
//  Mirror of the phone's ui/theme/Obsidian.kt: same names, tokens and timings,
//  with pointer hover where the phone uses touch and tilt. The approved concept
//  (both the phone and the PC window) lives at SentinelX/branding/concepts/.
//  Keep the numbers in step when changing either.
// ═════════════════════════════════════════════════════════════════════════════

// ── Tokens ───────────────────────────────────────────────────────────────────

/** Black glass — the page itself. */
val ObsidianVoid = Color(0xFF06060A)
/** Tile glass, top-left of its 160° gradient. */
val ObsidianGlassTop = Color(0xFF17171E)
/** Tile glass, bottom-right. */
val ObsidianGlassBottom = Color(0xFF0D0D12)
/** The sigil's inner disc. */
val ObsidianInk = Color(0xFF0B0B10)
/** Gold at its hottest — the molten edge, the progress ring, display gradients. */
val MoltenGold = GoldShimmer

/** Gold display text: molten at the top, aged at the foot. */
val GoldInscription = Brush.verticalGradient(listOf(GoldShimmer, GoldTarnished, GoldDark))

// ── Timings ──────────────────────────────────────────────────────────────────

object ObsidianMotion {
    /**
     * One lap of the molten highlight. Slower than the phone's 7 s: a desktop user
     * sits closer and for longer, and peripheral motion wears.
     */
    const val EDGE_PERIOD_MS = 9_000
    const val TICKS_PERIOD_MS = 30_000
    const val RUNES_PERIOD_MS = 90_000
    /** Nebula drift, one way (it ping-pongs) — 26 s, as the desktop always had. */
    const val NEBULA_PERIOD_MS = 26_000
    /** The sigil's flash after a successful unlock. */
    const val SEAL_FLASH_MS = 600
    /** The two halves of the seal sliding apart. */
    const val SEAL_SPLIT_MS = 550
    /** Expo-out with a hard start: a curtain yanked, not drifted. */
    val Split = CubicBezierEasing(0.7f, 0f, 0.2f, 1f)
}

/**
 * Compose Desktop cannot read an OS "reduce motion" switch, so this is always false
 * for now. Kept as a function so every primitive already asks — wiring a real
 * setting later is one line.
 */
@Composable
fun rememberReduceMotion(): Boolean = false

// ── Shared clock ─────────────────────────────────────────────────────────────

/**
 * Where a repeating cycle of [periodMillis] stands right now, 0..1, read from the
 * monotonic clock rather than from when the caller was composed — so the gate and
 * the curtain that replaces it draw ambient motion at the same phase.
 */
fun clockPhase(periodMillis: Int): Float =
    ((System.nanoTime() / 1_000_000L) % periodMillis).toFloat() / periodMillis

/** [clockPhase] folded into a 0→1→0 swing, eased at both ends. */
fun clockSwing(periodMillis: Int): Float {
    val p = clockPhase(periodMillis * 2)
    val t = 1f - abs(2f * p - 1f)
    return t * t * (3f - 2f * t)
}

/** A per-frame [clockPhase]; read `.value` in a draw lambda. Still when [frozen]. */
@Composable
fun rememberClockPhase(periodMillis: Int, frozen: Boolean = false, swing: Boolean = false): State<Float> {
    val read = { if (swing) clockSwing(periodMillis) else clockPhase(periodMillis) }
    val phase = remember { mutableFloatStateOf(read()) }
    if (!frozen) {
        LaunchedEffect(periodMillis, swing) {
            while (true) withFrameMillis { phase.floatValue = read() }
        }
    }
    return phase
}

// ── Molten edge ──────────────────────────────────────────────────────────────

/**
 * A hairline gold border with a molten highlight lapping it forever: an even-odd
 * ring clip with a sweep gradient rotated inside it. [offset] (0..1) staggers
 * neighbours so a grid never pulses in unison.
 */
fun Modifier.moltenEdge(
    corner: Dp = 16.dp,
    width: Dp = 1.dp,
    periodMillis: Int = ObsidianMotion.EDGE_PERIOD_MS,
    offset: Float = 0f,
    rest: Color = GoldTarnished.copy(alpha = 0.16f),
): Modifier = composed {
    val reduce = rememberReduceMotion()
    val phase = rememberClockPhase(periodMillis, frozen = reduce)
    drawWithCache {
        val w = width.toPx()
        val r = corner.toPx()
        val ring = Path().apply {
            fillType = PathFillType.EvenOdd
            addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(r)))
            addRoundRect(
                RoundRect(
                    Rect(Offset(w, w), Size(size.width - 2 * w, size.height - 2 * w)),
                    CornerRadius((r - w).coerceAtLeast(0f))
                )
            )
        }
        val mid = Offset(size.width / 2f, size.height / 2f)
        val sweep = Brush.sweepGradient(
            0f to Color.Transparent, 0.68f to Color.Transparent,
            0.80f to MoltenGold, 0.86f to GoldTarnished,
            0.96f to Color.Transparent, 1f to Color.Transparent,
            center = mid
        )
        val reach = hypot(size.width, size.height)
        onDrawWithContent {
            drawContent()
            clipPath(ring) {
                drawRect(rest)
                rotate(((phase.value + offset) % 1f) * 360f, pivot = mid) {
                    drawRect(sweep, topLeft = Offset(mid.x - reach, mid.y - reach), size = Size(reach * 2, reach * 2))
                }
            }
        }
    }
}

// ── Hover tilt ───────────────────────────────────────────────────────────────

/**
 * The desktop's answer to the phone's tiltOnTouch: the surface leans toward the
 * pointer while it is over it and springs flat when it leaves. Consumes nothing,
 * so clicks underneath still land.
 */
fun Modifier.hoverTilt(maxTiltDegrees: Float = 6f): Modifier = composed {
    if (rememberReduceMotion()) return@composed this
    val rotX = remember { Animatable(0f) }
    val rotY = remember { Animatable(0f) }
    val lift = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val follow = spring<Float>(dampingRatio = 1f, stiffness = 500f)
    val settle = spring<Float>(dampingRatio = 0.6f, stiffness = 260f)
    this
        .pointerInput(maxTiltDegrees) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent()
                    val p = e.changes.firstOrNull()?.position ?: continue
                    when (e.type) {
                        PointerEventType.Enter, PointerEventType.Move -> {
                            val nx = (p.x / size.width).coerceIn(0f, 1f) * 2f - 1f
                            val ny = (p.y / size.height).coerceIn(0f, 1f) * 2f - 1f
                            scope.launch { rotY.animateTo(nx * maxTiltDegrees, follow) }
                            scope.launch { rotX.animateTo(-ny * maxTiltDegrees, follow) }
                            scope.launch { lift.animateTo(1f, follow) }
                        }
                        PointerEventType.Exit -> {
                            scope.launch { rotY.animateTo(0f, settle) }
                            scope.launch { rotX.animateTo(0f, settle) }
                            scope.launch { lift.animateTo(0f, settle) }
                        }
                    }
                }
            }
        }
        .graphicsLayer {
            rotationX = rotX.value
            rotationY = rotY.value
            translationY = -3.dp.toPx() * lift.value
            cameraDistance = 12f * density
        }
}

// ── Rune tile ────────────────────────────────────────────────────────────────

/**
 * The Obsidian Court tile: black glass at 160°, a molten edge, a rune engraved
 * faintly in the corner, an uppercase label, and whatever value [content] draws.
 */
@Composable
fun ObsidianTile(
    label: String,
    modifier: Modifier = Modifier,
    rune: String? = null,
    edgeOffset: Float = 0f,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier
            .hoverTilt(6f)
            .clip(shape)
            .then(
                if (onClick != null) Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
                else Modifier
            )
            .background(Brush.linearGradient(listOf(ObsidianGlassTop, ObsidianGlassBottom)))
            .moltenEdge(16.dp, offset = edgeOffset)
    ) {
        if (rune != null) {
            Text(
                rune,
                modifier = Modifier.align(Alignment.TopEnd).padding(end = 12.dp),
                color = GoldTarnished.copy(alpha = 0.09f),
                fontSize = 52.sp,
                fontFamily = CinzelFamily,
            )
        }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                label.uppercase(),
                color = TextSubtle,
                fontSize = 11.sp,
                fontFamily = CormorantFamily,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
            )
            content()
        }
    }
}

// ── The sigil ────────────────────────────────────────────────────────────────

private const val RUNES = "ᚠᚢᚦᚨᚱᚲᚷᚹᚺᚾᛁᛃᛇᛈᛉᛊᛏᛒᛖᛗᛚᛜᛞᛟ"

/**
 * The gate's sigil: dashed tick ring, slow rune ring, molten progress ring, the
 * logo at the heart. A pure function of its arguments plus the shared clock, which
 * is what lets [SealCurtain] redraw the gate's final frame exactly.
 *
 * @param progress the molten ring, 0..1 (the gate fills it while the key derives).
 * @param flash the unlock flash, 0..1.
 * @param emphasis 0 at rest, 1 while working: runes brighten, glow swells.
 * @param sigil modifier for the logo — where the gate hangs its refusal shake.
 */
@Composable
fun SealSigil(
    progress: Float,
    flash: Float,
    emphasis: Float,
    modifier: Modifier = Modifier,
    diameter: Dp = 250.dp,
    sigil: Modifier = Modifier,
) {
    val reduce = rememberReduceMotion()
    val ticks = rememberClockPhase(ObsidianMotion.TICKS_PERIOD_MS, frozen = reduce)
    val runeTurn = rememberClockPhase(ObsidianMotion.RUNES_PERIOD_MS, frozen = reduce)
    val pulse = rememberClockPhase(2_400, frozen = reduce, swing = true)
    val measurer = rememberTextMeasurer()
    val runeLayouts = remember(measurer) {
        val style = TextStyle(fontSize = 12.sp, color = GoldTarnished)
        RUNES.map { measurer.measure(it.toString(), style) }
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(diameter)
            .graphicsLayer {
                val s = 1f + 0.08f * flash
                scaleX = s; scaleY = s
            }
    ) {
        Box(
            Modifier.fillMaxSize().drawBehind {
                val c = center
                val outer = size.minDimension / 2f - 5.dp.toPx()

                rotate(ticks.value * 360f, c) {
                    val n = 96
                    for (i in 0 until n) {
                        val a = (i * 2 * PI / n).toFloat()
                        val r1 = outer - 3.dp.toPx(); val r2 = outer
                        drawLine(
                            GoldTarnished.copy(alpha = 0.32f + 0.25f * emphasis),
                            Offset(c.x + cos(a) * r1, c.y + sin(a) * r1),
                            Offset(c.x + cos(a) * r2, c.y + sin(a) * r2),
                            strokeWidth = 1.2.dp.toPx()
                        )
                    }
                }

                val runeR = outer - 22.dp.toPx()
                rotate(-runeTurn.value * 360f, c) {
                    runeLayouts.forEachIndexed { i, layout ->
                        rotate(i * (360f / runeLayouts.size), c) {
                            drawText(
                                layout,
                                topLeft = Offset(c.x - layout.size.width / 2f, c.y - runeR - layout.size.height / 2f),
                                alpha = 0.45f + 0.45f * emphasis
                            )
                        }
                    }
                }

                val ringR = outer - 40.dp.toPx()
                val tl = Offset(c.x - ringR, c.y - ringR)
                val sz = Size(ringR * 2, ringR * 2)
                drawCircle(GoldTarnished.copy(alpha = 0.18f), ringR, c, style = Stroke(3.dp.toPx()))
                val sweep = progress * 360f
                if (sweep > 0.5f) {
                    drawArc(MoltenGold.copy(alpha = 0.22f), -90f, sweep, false, tl, sz, style = Stroke(9.dp.toPx(), cap = StrokeCap.Round))
                    drawArc(
                        Brush.sweepGradient(listOf(GoldTarnished, MoltenGold, GoldTarnished), center = c),
                        -90f, sweep, false, tl, sz, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
                    )
                    val tip = ((-90f + sweep) * PI / 180f).toFloat()
                    val tp = Offset(c.x + cos(tip) * ringR, c.y + sin(tip) * ringR)
                    drawCircle(MoltenGold.copy(alpha = 0.35f), 9.dp.toPx(), tp)
                    drawCircle(Color.White.copy(alpha = 0.9f), 3.dp.toPx(), tp)
                }
                if (flash > 0f) {
                    drawCircle(
                        Brush.radialGradient(listOf(CyanGlow.copy(alpha = 0.55f * flash), Color.Transparent), center = c, radius = ringR * 1.25f),
                        ringR * 1.25f, c
                    )
                }
            }
        )
        Image(
            painter = painterResource("sentinel_logo.png"),
            contentDescription = "SentinelX seal",
            modifier = sigil
                .size(diameter * 0.56f)
                .clip(CircleShape)
                .drawBehind {
                    drawCircle(
                        Brush.radialGradient(
                            listOf(
                                GoldTarnished.copy(alpha = 0.10f + 0.12f * pulse.value + 0.30f * emphasis),
                                CyanGlow.copy(alpha = 0.10f * flash),
                                Color.Transparent
                            )
                        ),
                        radius = size.maxDimension * 0.8f
                    )
                }
        )
    }
}

// ── The gate ─────────────────────────────────────────────────────────────────

/** Height of the area under the title. Fixed so the gate and the curtain line up. */
val GateFormHeight = 250.dp

/**
 * The gate's whole face: nebula, sigil, title, a subtitle and a fixed-height area
 * beneath for whatever the gate is asking. The unlock screen fills [form] with the
 * password field; [SealCurtain] fills it with "UNSEALED". Same layout, same clock,
 * so the cut between them is invisible.
 */
@Composable
fun GateFace(
    progress: Float,
    flash: Float,
    emphasis: Float,
    subtitle: String,
    sigil: Modifier = Modifier,
    form: @Composable ColumnScope.() -> Unit,
) {
    SentinelBackground {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(420.dp)) {
                SealSigil(progress, flash, emphasis, sigil = sigil)
                Spacer(Modifier.height(18.dp))
                Text(
                    "SENTINEL X",
                    style = TextStyle(brush = GoldInscription),
                    fontSize = 34.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = CinzelFamily,
                    letterSpacing = 9.sp
                )
                Text(
                    subtitle,
                    color = TextSubtle,
                    fontSize = 11.sp,
                    fontFamily = CinzelFamily,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 4.sp
                )
                Spacer(Modifier.height(30.dp))
                Column(
                    Modifier.fillMaxWidth().height(GateFormHeight),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    content = form
                )
            }
        }
    }
}

/** The words under the sigil once the gate has accepted you. */
@Composable
fun SealStatusUnsealed() {
    Text(
        "UNSEALED",
        color = MoltenGold,
        fontSize = 14.sp,
        fontFamily = CinzelFamily,
        fontWeight = FontWeight.Bold,
        letterSpacing = 5.sp,
        modifier = Modifier.padding(top = 24.dp)
    )
}

// ── The curtain ──────────────────────────────────────────────────────────────

private val LeftHalf = GenericShape { size, _ -> addRect(Rect(0f, 0f, size.width / 2f, size.height)) }
private val RightHalf = GenericShape { size, _ -> addRect(Rect(size.width / 2f, 0f, size.width, size.height)) }

/**
 * The seal splitting open over the app shell. Two copies of the gate's final frame,
 * each clipped to one half, slide to the window edges — on a wide screen it is a
 * real curtain. Calls [onOpened] when they are gone.
 */
@Composable
fun SealCurtain(subtitle: String, onOpened: () -> Unit) {
    val reduce = rememberReduceMotion()
    val open = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (!reduce) open.animateTo(1f, tween(ObsidianMotion.SEAL_SPLIT_MS, easing = ObsidianMotion.Split))
        onOpened()
    }
    if (reduce) return
    Box(Modifier.fillMaxSize()) {
        listOf(-1f to LeftHalf, 1f to RightHalf).forEach { (side, half) ->
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = side * open.value * size.width / 2f
                        shape = half
                        clip = true
                    }
                    .drawWithCache {
                        val x = size.width / 2f - side * 0.5.dp.toPx()
                        onDrawWithContent {
                            drawContent()
                            drawLine(GoldTarnished.copy(alpha = 0.35f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                        }
                    }
            ) {
                GateFace(progress = 1f, flash = 0f, emphasis = 1f, subtitle = subtitle) { SealStatusUnsealed() }
            }
        }
    }
}
