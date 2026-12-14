package gr.budget5030.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

class DonutPart(val value: Double, val color: Color, val inner: String, val outer: String, val outerSub: String)

/** Κείμενο μέσα σε Canvas (πολυπλατφορμικό αντί για android.graphics.Paint). */
private enum class Al { L, C, R }
private fun DrawScope.label(tm: TextMeasurer, text: String, x: Float, baseline: Float, al: Al, sizeSp: Float, bold: Boolean, color: Color) {
    if (text.isEmpty()) return
    val st = TextStyle(fontSize = (sizeSp / density / fontScale).sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, color = color)
    val lay = tm.measure(text, st)
    val left = when (al) { Al.L -> x; Al.C -> x - lay.size.width / 2f; Al.R -> x - lay.size.width }
    drawText(lay, topLeft = Offset(left, baseline - lay.firstBaseline))
}
private fun widthOf(tm: TextMeasurer, d: DrawScope, text: String, sizePx: Float, bold: Boolean): Float =
    tm.measure(text, TextStyle(fontSize = (sizePx / d.density / d.fontScale).sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)).size.width.toFloat()

/** Δακτύλιος 50/30/20: ποσοστό μέσα στο κομμάτι, ποσό περιμετρικά, καθαρά έσοδα στο κέντρο. */
@Composable
fun Donut(parts: List<DonutPart>, centerTop: String, centerBottom: String) {
    val total = parts.sumOf { max(0.0, it.value) }
    val tm = rememberTextMeasurer()
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
    Canvas(Modifier.widthIn(max = 560.dp).fillMaxWidth().aspectRatio(1.35f)) {
        val w = size.width; val h = size.height
        val r = minOf(w * 0.22f, h * 0.34f)
        val c = Offset(w / 2, h / 2)
        val sw = r * 0.38f
        var a0 = -90f
        val dark = Color(0xFF1E2440); val grey = Color(0xFF5C6482)
        if (total <= 0) drawCircle(C.line, r, c, style = Stroke(sw))
        parts.forEach { p ->
            if (p.value <= 0 || total <= 0) return@forEach
            val sweep = (p.value / total * 360).toFloat()
            drawArc(p.color, a0, sweep - 1.2f, false, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = Stroke(sw))
            val mid = Math.toRadians((a0 + sweep / 2).toDouble())
            val ts = sw * 0.42f
            label(tm, p.inner, (c.x + r * cos(mid)).toFloat(), (c.y + r * sin(mid) + ts / 3).toFloat(), Al.C, ts, true, Color.White)
            val ro = r + sw / 2 + 10.dp.toPx()
            var ox = (c.x + ro * cos(mid)).toFloat(); val oy = (c.y + ro * sin(mid)).toFloat()
            val al = if (cos(mid) > 0.25) Al.L else if (cos(mid) < -0.25) Al.R else Al.C
            val big = 12.sp.toPx(); val small = 10.sp.toPx()
            val tw = maxOf(widthOf(tm, this, p.outer, big, true), widthOf(tm, this, p.outerSub, small, false)) + 2.dp.toPx()
            ox = when (al) { Al.L -> minOf(ox, w - tw); Al.R -> maxOf(ox, tw); Al.C -> ox.coerceIn(tw / 2, w - tw / 2) }
            val dy = if (sin(mid) > 0.3) big else if (sin(mid) < -0.3) -big * 0.6f else 0f
            label(tm, p.outer, ox, oy + dy, al, big, true, dark)
            label(tm, p.outerSub, ox, oy + dy + big, al, small, false, grey)
            a0 += sweep
        }
        label(tm, centerTop, c.x, c.y - 4.dp.toPx(), Al.C, 11.sp.toPx(), false, grey)
        label(tm, centerBottom, c.x, c.y + 14.dp.toPx(), Al.C, 14.sp.toPx(), true, Color(0xFF22305A))
    }
    }
}

class BarSeries(val label: String, val color: Color, val values: List<Double>)

/** Ομαδοποιημένες μπάρες ανά μήνα (Έσοδα / Έξοδα). */
@Composable
fun GroupedBars(series: List<BarSeries>, xLabels: List<String>) {
    val maxV = series.flatMap { it.values }.maxOrNull()?.takeIf { it > 0 } ?: 1.0
    val tm = rememberTextMeasurer()
    Column {
        Canvas(Modifier.fillMaxWidth().height(190.dp)) {
            val n = xLabels.size
            val gw = size.width / n
            val bw = gw * 0.7f / series.size
            val hh = size.height - 16.dp.toPx()
            for (k in 0..4) { val y = hh * k / 4; drawLine(C.line, Offset(0f, y), Offset(size.width, y), 1f) }
            for (i in 0 until n) {
                series.forEachIndexed { si, s ->
                    val v = s.values.getOrNull(i) ?: 0.0
                    val bh = (v / maxV * hh).toFloat()
                    val x = gw * i + gw * 0.15f + bw * si
                    if (bh > 0) drawRoundRect(s.color, Offset(x, hh - bh), Size(bw - 1.5f, bh), androidx.compose.ui.geometry.CornerRadius(3f, 3f))
                }
                label(tm, xLabels[i], gw * i + gw / 2, size.height - 2.dp.toPx(), Al.C, 10.sp.toPx(), false, Color(0xFF5C6482))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 6.dp)) {
            series.forEach { s -> Row(verticalAlignment = Alignment.CenterVertically) { Swatch(s.color); Text(" " + s.label, fontSize = 12.sp, color = C.ink2) } }
        }
    }
}

class HBarRow(val label: String, val value: Double, val color: Color)

/** «Πού πήγαν τα χρήματά μου»: οριζόντιες μπάρες με ποσό και ποσοστό του συνόλου. */
@Composable
fun HBars(app: AppState, rows: List<HBarRow>, total: Double) {
    if (rows.isEmpty()) { Empty(app.t("noSpend")); return }
    val maxV = rows.maxOf { it.value }.takeIf { it > 0 } ?: 1.0
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { r ->
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.label, Modifier.weight(1f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(app.fmt.money(r.value), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text("  " + (if (total > 0) app.fmt.nf(r.value / total * 100, 0) + "%" else ""), fontSize = 12.sp, color = C.ink2, modifier = Modifier.width(42.dp))
                }
                Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)).background(C.lavSoft)) {
                    Box(Modifier.fillMaxWidth((r.value / maxV).toFloat().coerceIn(0f, 1f)).height(8.dp).clip(RoundedCornerShape(50)).background(r.color))
                }
            }
        }
    }
}
