package com.example.metroalarm

import android.provider.Settings
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

enum class AppLang { EN, AR }

private val ORANGE = Color(0xFFFF8A00)
private val GREEN = Color(0xFF00D26A)
private val MAP_BG_LIGHT = Color(0xFFF4F4F2)
private val MAP_BG_DARK = Color(0xFF1C1B19)
private val TEXT_LIGHT = Color(0xFF111111)
private val TEXT_ON_DARK = Color(0xFFF2F2F0)
private val RED = Color(0xFFE53935)

private fun lineColor(n: Int, dark: Boolean) = when (n) {
    1 -> if (dark) Color(0xFF8FA5F0) else Color(0xFF2F4FA3)
    2 -> RED
    else -> if (dark) Color(0xFFC58BEA) else Color(0xFF6A1B9A)
}

private class TapInfo(val node: PathNode)

@Composable
fun LiveTrainMap(
    active: Boolean,
    legs: List<Leg>,
    legIdx: Int,
    anchorIdx: Int,
    anchorT: Long,
    defSeg: Double,
    lang: AppLang,
    trainIcon: TrainIcon,
    onPick: ((Int, Int) -> Unit)?
) {
    val emptyMsg = tr(lang, "Choose two different stations to see the route map.", "اختر محطتين مختلفتين لعرض خريطة الرحلة.")
    if (legs.isEmpty()) {
        Text(emptyMsg)
        return
    }

    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(active) {
        while (active) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    val animScale = remember {
        try {
            Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        } catch (_: Throwable) {
            1f
        }
    }
    val motion = animScale > 0f

    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val mapBg = if (dark) MAP_BG_DARK else MAP_BG_LIGHT
    val textColor = if (dark) TEXT_ON_DARK else TEXT_LIGHT
    val rtl = lang == AppLang.AR

    val li = legIdx.coerceIn(0, legs.lastIndex)
    val leg = legs[li]
    val st = Metro.lines[leg.route].stations
    val dir = if (leg.to >= leg.from) 1 else -1
    val stops = abs(leg.to - leg.from)
    val routePos: Float = if (active) {
        Timetable.posAt(
            ctx, st, anchorIdx.coerceIn(0, st.lastIndex), anchorT, dir, now, defSeg, Timetable.all(ctx)
        )
    } else {
        leg.from - dir * 0.5f
    }
    // The train stops at the exit; the warning needs a confirmed station beyond it
    val signed = ((routePos - leg.from) * dir).coerceAtMost(stops.toFloat())
    val destPassed = active && dir * (anchorIdx - leg.to) > 0

    val nodes = remember(legs) { TripPath.build(legs) }
    val n = nodes.size
    if (n == 0) {
        Text(emptyMsg)
        return
    }

    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val toPx: (Float) -> Float = { v -> with(density) { v.dp.toPx() } }

    val labels = remember(nodes, lang, dark) {
        nodes.map { node ->
            val ar = Names.arabicOrNull(node.name)
            val texts = if (ar == null) listOf(node.name)
            else if (lang == AppLang.AR) listOf(ar, node.name)
            else listOf(node.name, ar)
            val others = (Metro.interchanges[node.name] ?: emptyList()) - node.line
            val color = if (others.isNotEmpty()) lineColor(others.first(), dark) else textColor
            texts.map {
                measurer.measure(it, TextStyle(color = color, fontSize = 11.sp), softWrap = false, maxLines = 1)
            }
        }
    }
    val legLabels = remember(legs, dark, lang) {
        legs.map {
            measurer.measure(
                routeText(lang, it.route),
                TextStyle(
                    color = lineColor(Metro.lineNumbers[it.route], dark),
                    fontSize = 12.sp, fontWeight = FontWeight.Bold
                ),
                softWrap = false, maxLines = 1
            )
        }
    }
    val legStart = remember(nodes, legs) {
        legs.indices.map { l ->
            val first = nodes.indexOfFirst { it.leg == l }.coerceAtLeast(0)
            if (l == 0) first else (first - 1).coerceAtLeast(0)
        }
    }
    val legEnd = remember(nodes, legs) {
        legs.indices.map { l -> nodes.indexOfLast { it.leg == l }.coerceAtLeast(0) }
    }

    val spacing = toPx(56f)
    val padL = toPx(28f)
    val padR = toPx(120f)
    val totalW = padL + padR + (n - 1) * spacing
    val y1 = toPx(140f)
    val totalH = toPx(235f)
    fun xOf(p: Float): Float {
        val x = padL + p * spacing
        return if (rtl) totalW - x else x
    }

    val pathPos = legStart[li] + signed
    val curP = pathPos.coerceIn(0f, (n - 1).toFloat())
    val curX = xOf(curP)

    // ----- Animations -----
    var lastTarget by remember { mutableFloatStateOf(pathPos) }
    val jump = abs(pathPos - lastTarget) > 1.5f
    SideEffect { lastTarget = pathPos }
    val trainSpec: AnimationSpec<Float> = when {
        !motion -> snap()
        jump -> tween(800, easing = FastOutSlowInEasing)
        else -> tween(1000, easing = LinearEasing)
    }
    val trainAnim = animateFloatAsState(targetValue = pathPos, animationSpec = trainSpec, label = "trainPos")

    val fx = rememberInfiniteTransition(label = "mapFx")
    val pulseAnim = fx.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse"
    )
    val flowAnim = fx.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart),
        label = "flow"
    )
    val bobAnim = fx.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "bob"
    )

    val scroll = rememberScrollState()
    var viewportW by remember { mutableIntStateOf(0) }
    LaunchedEffect(curP.roundToInt(), viewportW, n, rtl) {
        val target = (curX - viewportW / 2f).toInt().coerceAtLeast(0)
        if (motion) {
            scroll.animateScrollTo(target, animationSpec = tween(800, easing = FastOutSlowInEasing))
        } else {
            scroll.scrollTo(target)
        }
    }

    var tap by remember { mutableStateOf<TapInfo?>(null) }

    Column {
        if (destPassed) {
            Text(
                tr(
                    lang,
                    "Warning: you passed your exit station (${Names.display(st[leg.to], lang)})",
                    "تحذير: تجاوزت محطة نزولك (${Names.display(st[leg.to], lang)})"
                ),
                color = RED, fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
        }

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Box(
                Modifier.fillMaxWidth().background(mapBg)
                    .onSizeChanged { viewportW = it.width }
                    .horizontalScroll(scroll)
            ) {
                Canvas(
                    Modifier
                        .size(with(density) { totalW.toDp() }, with(density) { totalH.toDp() })
                        .pointerInput(nodes, rtl, totalW) {
                            detectTapGestures { o ->
                                var best = -1
                                var bestD = Float.MAX_VALUE
                                for (k in 0 until n) {
                                    val d = (Offset(xOf(k.toFloat()), y1) - o).getDistance()
                                    if (d < bestD) { bestD = d; best = k }
                                }
                                if (best >= 0 && bestD < toPx(28f)) tap = TapInfo(nodes[best])
                            }
                        }
                ) {
                    val ap = trainAnim.value
                    val pulse = pulseAnim.value
                    val flow = flowAnim.value
                    val bob = bobAnim.value
                    val r = toPx(7f)
                    val sr = toPx(2.6f)
                    val twoPi = (2.0 * PI).toFloat()
                    val endK = legEnd[li]

                    // Line bars and labels under the path
                    legs.forEachIndexed { l, lg ->
                        val a = legStart[l]
                        val b = legEnd[l]
                        val c = lineColor(Metro.lineNumbers[lg.route], dark)
                        val ya = y1 + toPx(46f)
                        drawLine(c, Offset(xOf(a.toFloat()), ya), Offset(xOf(b.toFloat()), ya), strokeWidth = toPx(4f))
                        val lay = legLabels[l]
                        val mid = (xOf(a.toFloat()) + xOf(b.toFloat())) / 2f
                        drawText(lay, topLeft = Offset(mid - lay.size.width / 2f, y1 + toPx(54f)))
                    }

                    // Dots between stations (flowing wave ahead of the train)
                    for (k in 0 until n - 1) {
                        val a = Offset(xOf(k.toFloat()), y1)
                        val b = Offset(xOf(k + 1f), y1)
                        for (j in 1..3) {
                            val t = j / 4f
                            val p = k + t
                            val passed = active && p <= ap + 0.001f
                            val base = if (passed) ORANGE else GREEN
                            var alpha = 1f
                            if (active && motion && p > ap && p <= endK.toFloat()) {
                                val g = k * 3 + (j - 1)
                                alpha = 0.35f + 0.65f * (0.5f + 0.5f * sin(twoPi * (flow - g * 0.12f)))
                            }
                            drawCircle(base.copy(alpha = alpha), sr, lerp(a, b, t))
                        }
                    }

                    // Pulsing ring at your exit / change station
                    if (active && motion) {
                        val pEnd = Offset(xOf(endK.toFloat()), y1)
                        val ringColor = if (destPassed) RED else ORANGE
                        drawCircle(
                            ringColor.copy(alpha = (1f - pulse) * 0.6f),
                            r + toPx(4f) + pulse * toPx(14f), pEnd,
                            style = Stroke(toPx(2f))
                        )
                    }

                    // Stations
                    nodes.forEachIndexed { k, nd ->
                        val p = Offset(xOf(k.toFloat()), y1)
                        val passed = active && k <= ap + 0.001f
                        var c = if (passed) ORANGE else GREEN
                        if (destPassed && k == endK) c = RED
                        val prox = if (active && motion) 1f - min(1f, abs(ap - k)) else 0f
                        val rr = r * (1f + 0.4f * prox)
                        drawCircle(c, rr, p)
                        drawCircle(lineColor(nd.line, dark), rr + toPx(2.5f), p, style = Stroke(toPx(2f)))
                        val change = nd.changeToRoute
                        if (change != null) {
                            drawCircle(
                                lineColor(Metro.lineNumbers[change], dark), rr + toPx(6f), p,
                                style = Stroke(toPx(2.5f))
                            )
                        }

                        val layouts = labels[k]
                        val lineH = layouts.first().size.height.toFloat()
                        val angle = if (rtl) 45f else -45f
                        withTransform({
                            translate(p.x, p.y - (r + toPx(8f)))
                            rotate(angle, Offset.Zero)
                        }) {
                            layouts.forEachIndexed { q, l ->
                                val x = if (rtl) -l.size.width.toFloat() else 0f
                                val y = -lineH * layouts.size / 2f + q * lineH
                                drawText(l, topLeft = Offset(x, y))
                            }
                        }
                    }

                    // Train
                    if (active) {
                        val x = xOf(ap.coerceIn(-1f, n.toFloat()))
                        val dy = if (motion) toPx(1.5f) * sin(twoPi * bob) else 0f
                        drawTrainIcon(trainIcon, Offset(x, y1 + toPx(22f) + dy), !rtl)
                    }
                }
            }
        }
    }

    tap?.let { t ->
        val nd = t.node
        val parts = ArrayList<String>()
        val others = (Metro.interchanges[nd.name] ?: emptyList()) - nd.line
        val change = nd.changeToRoute
        if (change != null) {
            parts.add(
                tr(
                    lang,
                    "Change here: take ${routeText(lang, change)} next.",
                    "بدّل هنا: استقل ${routeText(lang, change)} بعد ذلك."
                )
            )
        } else if (others.isNotEmpty()) {
            parts.add(
                tr(
                    lang,
                    "Interchange station with Line " + others.joinToString(" / Line ") +
                            ". You do not change here on this trip.",
                    "محطة تبديل مع الخط " + others.joinToString(" / الخط ") +
                            ". لن تبدّل هنا في هذه الرحلة."
                )
            )
        }

        val canPick = onPick != null && active && nd.leg >= li
        if (canPick) {
            if (nd.leg == li) {
                val curIdx = routePos.roundToInt().coerceIn(0, st.lastIndex)
                if (nd.idx == anchorIdx) {
                    parts.add(tr(lang, "This is already your last confirmed station.", "هذه هي آخر محطة أكدتها."))
                } else if (dir * nd.idx < dir * anchorIdx) {
                    parts.add(
                        tr(
                            lang,
                            "This station is behind your last confirmed station. Confirm it only if the earlier estimate was wrong.",
                            "هذه المحطة قبل آخر محطة أكدتها. أكدها فقط إذا كان التقدير السابق خاطئًا."
                        )
                    )
                } else {
                    val diff = abs(nd.idx - routePos)
                    if (diff >= 3f) {
                        parts.add(
                            tr(
                                lang,
                                "The map estimates you are near ${Names.display(st[curIdx], lang)}. " +
                                        "This choice is ${diff.roundToInt()} stops away. Estimates can be wrong, so you decide.",
                                "تقدّر الخريطة أنك قرب ${Names.display(st[curIdx], lang)}. " +
                                        "هذا الاختيار يبعد ${diff.roundToInt()} محطات. التقديرات قد تخطئ، والقرار لك."
                            )
                        )
                    } else {
                        parts.add(
                            tr(
                                lang,
                                "Matches the estimate (within ${"%.1f".format(diff)} stops).",
                                "يطابق التقدير (ضمن ${"%.1f".format(diff)} محطة)."
                            )
                        )
                    }
                }
                parts.add(
                    tr(
                        lang,
                        "Confirming sets your position here, corrects the arrival time, and teaches the app your real travel times.",
                        "التأكيد يحدد موقعك هنا، ويصحح وقت الوصول، ويعلّم التطبيق أوقات رحلتك الفعلية."
                    )
                )
            } else {
                parts.add(
                    tr(
                        lang,
                        "This station is on a later part of your trip. Confirming it moves you to that part.",
                        "هذه المحطة في جزء لاحق من رحلتك. تأكيدها ينقلك إلى ذلك الجزء."
                    )
                )
            }
        } else if (active && nd.leg < li) {
            parts.add(tr(lang, "You have already passed this part of the trip.", "لقد تجاوزت هذا الجزء من الرحلة."))
        }

        AlertDialog(
            onDismissRequest = { tap = null },
            title = { Text(Names.display(nd.name, lang)) },
            text = { Text(parts.joinToString("\n\n")) },
            confirmButton = {
                if (canPick) {
                    TextButton(onClick = { onPick?.invoke(nd.leg, nd.idx); tap = null }) {
                        Text(tr(lang, "I'm here now", "أنا هنا الآن"))
                    }
                } else {
                    TextButton(onClick = { tap = null }) { Text(tr(lang, "OK", "حسنًا")) }
                }
            },
            dismissButton = if (canPick) {
                { TextButton(onClick = { tap = null }) { Text(tr(lang, "Cancel", "إلغاء")) } }
            } else null
        )
    }
}
