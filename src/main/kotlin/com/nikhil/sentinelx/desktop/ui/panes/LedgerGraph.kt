package com.nikhil.sentinelx.desktop.ui.panes

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nikhil.sentinelx.desktop.core.format.TransactionEntity
import com.nikhil.sentinelx.desktop.ui.components.GemCard
import com.nikhil.sentinelx.desktop.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.MaskFilter
import kotlin.math.abs
import kotlin.math.roundToInt

/** A single vertex of the running-balance line. */
private data class BalancePoint(
    val xNorm: Float,     // 0..1 position along the time axis
    val balance: Double,  // cumulative balance up to and including this transaction
    val timestamp: Long
)

private val graphDate = SimpleDateFormat("d MMM ''yy", Locale.getDefault())

/** The line traces itself over this long… */
private const val TRACE_MS = 950
/** …then its fill fades in beneath it. Trace + fill stay under 1.3 s. */
private const val FILL_MS = 320
/** Expo-ish out: the pen moves fast and settles onto the last point. */
private val TraceEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

/**
 * Cumulative-balance trend graph.
 *
 * This is the thing a phone genuinely cannot do well: it walks every transaction in
 * time order, accumulates the running balance, and draws the whole trajectory at once
 * — where the money went and when, not just today's total. It self-draws left-to-right
 * on appearance, and on desktop the mouse is a first-class input, so hovering anywhere
 * along the line reveals the exact balance and date at that moment.
 *
 * Time-based X (not evenly spaced by index): a burst of spending in one week and a
 * quiet month must look different, and index spacing would flatten that away.
 */
@Composable
fun BalanceTrendGraph(transactions: List<TransactionEntity>) {
    // A line needs at least two vertices; below that there is nothing to trend.
    if (transactions.size < 2) return

    val ordered = remember(transactions) { transactions.sortedBy { it.timestamp } }

    val points = remember(ordered) {
        val tMin = ordered.first().timestamp
        val tMax = ordered.last().timestamp
        val span = (tMax - tMin).toDouble()
        var running = 0.0
        ordered.mapIndexed { i, tx ->
            running += if (tx.isIncoming) tx.amount else -tx.amount
            // Fall back to even spacing when every stamp collides (same millisecond),
            // otherwise the whole line would pile onto x = 0.
            val xNorm = if (span > 0) ((tx.timestamp - tMin) / span).toFloat()
                        else i.toFloat() / (ordered.size - 1)
            BalancePoint(xNorm, running, tx.timestamp)
        }
    }

    // Include zero in the vertical range so the baseline is always on screen — a line
    // that never crosses zero should still show how far above or below it sits.
    val balances = points.map { it.balance }
    val maxY = (balances.maxOrNull() ?: 0.0).coerceAtLeast(0.0)
    val minY = (balances.minOrNull() ?: 0.0).coerceAtMost(0.0)
    val rangeY = (maxY - minY).takeIf { it > 0.0 } ?: 1.0

    val current = points.last().balance
    val positive = current >= 0

    // Self-draw, one shot per data set: the molten line traces itself left to right,
    // then the fill fades in beneath it. Replays only when the set of points changes
    // (switching accounts, editing the filter) — never on a loop.
    val reduce = rememberReduceMotion()
    val trace = remember { Animatable(0f) }
    val fill = remember { Animatable(0f) }
    LaunchedEffect(points.size, current) {
        if (reduce) {
            trace.snapTo(1f); fill.snapTo(1f)
            return@LaunchedEffect
        }
        trace.snapTo(0f); fill.snapTo(0f)
        trace.animateTo(1f, tween(TRACE_MS, easing = TraceEasing))
        fill.animateTo(1f, tween(FILL_MS, easing = LinearOutSlowInEasing))
    }

    val measure = remember { PathMeasure() }

    // Hover position in canvas pixels, or null when the cursor is off the plot.
    var hoverPx by remember { mutableStateOf<Float?>(null) }

    val density = LocalDensity.current
    val hInsetDp = 8.dp
    val vInsetDp = 16.dp

    // The glow is a real blur (a Skia mask filter on the stroke), not stacked strokes —
    // the concept's drop-shadow, softly lit rather than banded. Built once per density.
    val glowPaint = remember(density) {
        Paint().apply {
            style = PaintingStyle.Stroke
            strokeCap = StrokeCap.Round
            strokeJoin = StrokeJoin.Round
            strokeWidth = with(density) { 4.dp.toPx() }
            asFrameworkPaint().maskFilter =
                MaskFilter.makeBlur(FilterBlurMode.NORMAL, with(density) { 3.5.dp.toPx() })
        }
    }

    // Line tone: molten gold while the balance holds; cooling to red when it is under.
    val lineTone = if (positive) MoltenGold else ExpenseRed

    GemCard(accent = if (positive) GoldTarnished else ExpenseRed, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(
                    "BALANCE TREND",
                    color = if (positive) GoldTarnished else ExpenseRed,
                    fontSize = 10.sp, letterSpacing = 2.5.sp,
                    fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "${points.size} transactions · ${graphDate.format(Date(points.first().timestamp))} → ${graphDate.format(Date(points.last().timestamp))}",
                    color = TextSubtle, fontSize = 12.sp
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "CURRENT", color = TextSubtle, fontSize = 9.sp, letterSpacing = 2.sp,
                    fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    (if (positive) "+" else "−") + formatMoney(current),
                    color = if (positive) IncomeGreen else ExpenseRed,
                    fontSize = 22.sp, fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        BoxWithConstraints(Modifier.fillMaxWidth().height(190.dp)) {
            val boxWpx = with(density) { maxWidth.toPx() }
            val hPx = with(density) { hInsetDp.toPx() }
            val plotWpx = (boxWpx - 2 * hPx).coerceAtLeast(1f)

            // Which vertex the cursor is nearest, for the crosshair + tooltip.
            val hovered: BalancePoint? = hoverPx?.let { px ->
                val frac = ((px - hPx) / plotWpx).coerceIn(0f, 1f)
                points.minByOrNull { abs(it.xNorm - frac) }
            }

            Canvas(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            when (event.type) {
                                PointerEventType.Move, PointerEventType.Enter ->
                                    hoverPx = event.changes.first().position.x
                                PointerEventType.Exit -> hoverPx = null
                                else -> {}
                            }
                        }
                    }
                }
            ) {
                val w = size.width
                val h = size.height
                val vPad = vInsetDp.toPx()
                val plotH = h - 2 * vPad
                val plotW = w - 2 * hPx

                fun px(p: BalancePoint) = hPx + p.xNorm * plotW
                fun py(balance: Double): Float =
                    (vPad + ((maxY - balance) / rangeY).toFloat() * plotH)

                // Smooth cubic line through the vertices. Control points sit on the
                // vertical mid-x between neighbours, which curves the corners without
                // letting the line overshoot above a peak or below a trough.
                val line = Path().apply {
                    moveTo(px(points.first()), py(points.first().balance))
                    for (i in 1 until points.size) {
                        val a = points[i - 1]
                        val b = points[i]
                        val ax = px(a); val bx = px(b)
                        val cx = (ax + bx) / 2f
                        cubicTo(cx, py(a.balance), cx, py(b.balance), bx, py(b.balance))
                    }
                }

                // Area = the line, closed down to the baseline and back.
                val zeroY = py(0.0)
                val area = Path().apply {
                    addPath(line)
                    lineTo(px(points.last()), h)   // straight down to the baseline
                    lineTo(px(points.first()), h)  // across the bottom
                    close()                         // back up to the first vertex
                }

                // Fill first, faded in only once the line has finished tracing.
                if (fill.value > 0f) {
                    drawPath(
                        area,
                        brush = Brush.verticalGradient(
                            listOf(lineTone.copy(0.30f * fill.value), lineTone.copy(0f)),
                            startY = vPad, endY = h
                        )
                    )
                }

                // The traced portion of the line: a true pen stroke along the path, not
                // a clip wipe, so the curve itself is what draws.
                val tracing = trace.value < 1f
                val head: Offset?
                val drawn: Path
                if (tracing) {
                    measure.setPath(line, false)
                    val len = measure.length * trace.value
                    drawn = Path().also { measure.getSegment(0f, len, it, true) }
                    head = if (trace.value > 0f) measure.getPosition(len) else null
                } else {
                    drawn = line
                    head = null
                }

                // Soft glow under the stroke, then the crisp molten line on top.
                drawIntoCanvas { canvas ->
                    glowPaint.color = lineTone.copy(alpha = 0.55f)
                    canvas.drawPath(drawn, glowPaint)
                }
                drawPath(
                    drawn,
                    brush = if (positive) Brush.horizontalGradient(listOf(GoldBright, MoltenGold))
                    else Brush.horizontalGradient(listOf(MoltenGold, ExpenseRed)),
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                // The pen's hot tip while it is still writing.
                head?.let { tip ->
                    drawCircle(lineTone.copy(0.25f), radius = 7.dp.toPx(), center = tip)
                    drawCircle(MoltenGold, radius = 2.5.dp.toPx(), center = tip)
                }

                // Dashed zero baseline, only when the range actually straddles zero.
                if (minY < 0.0 && maxY > 0.0) {
                    drawLine(
                        color = TextMuted.copy(0.35f),
                        start = Offset(hPx, zeroY),
                        end = Offset(hPx + plotW, zeroY),
                        strokeWidth = 1f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f))
                    )
                }

                // Crosshair + marker at the hovered vertex (drawn last so it always sits
                // above the line, whatever the trace has reached).
                hovered?.let { p ->
                    val x = px(p)
                    val y = py(p.balance)
                    drawLine(
                        color = CyanGlow.copy(0.45f),
                        start = Offset(x, vPad),
                        end = Offset(x, h - vPad),
                        strokeWidth = 1f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 5f))
                    )
                    drawCircle(CyanGlow.copy(0.20f), radius = 9f, center = Offset(x, y))
                    drawCircle(CyanGlow, radius = 4f, center = Offset(x, y))
                    drawCircle(BackgroundDeep, radius = 1.6f, center = Offset(x, y))
                }
            }

            // Floating tooltip. Kept as real Text (not canvas glyphs) so it stays sharp
            // and themed; positioned over the hovered vertex and clamped inside the box.
            hovered?.let { p ->
                val tipW = 132.dp
                val tipWpx = with(density) { tipW.toPx() }
                val markerX = hPx + p.xNorm * plotWpx
                val left = (markerX - tipWpx / 2f).coerceIn(0f, (boxWpx - tipWpx).coerceAtLeast(0f))
                Column(
                    Modifier
                        .offset { IntOffset(left.roundToInt(), 0) }
                        .width(tipW)
                        .background(
                            Brush.linearGradient(listOf(ObsidianGlassTop, ObsidianGlassBottom)),
                            RoundedCornerShape(10.dp)
                        )
                        .border(1.dp, GoldTarnished.copy(0.25f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    Text(graphDate.format(Date(p.timestamp)), color = TextSubtle, fontSize = 12.sp)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        (if (p.balance >= 0) "+" else "−") + formatMoney(p.balance),
                        color = if (p.balance >= 0) IncomeGreen else ExpenseRed,
                        fontSize = 13.sp, fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Axis extremes, so the vertical scale is legible without a gridded Y axis.
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                "PEAK ${formatMoney(maxY)}", color = TextSubtle, fontSize = 10.sp,
                fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp
            )
            if (minY < 0.0) Text(
                "LOW −${formatMoney(minY)}", color = ExpenseRed.copy(0.75f), fontSize = 10.sp,
                fontFamily = CinzelFamily, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp
            )
        }
    }
}
