package com.example.metroalarm

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp

enum class TrainIcon { FRONT, SIDE }

object TrainIconStore {
    fun get(ctx: Context): Int =
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).getInt("trainIcon", 0).coerceIn(0, 1)

    fun set(ctx: Context, v: Int) {
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putInt("trainIcon", v).apply()
    }
}

fun DrawScope.drawTrainIcon(style: TrainIcon, c: Offset, headingRight: Boolean) {
    val dark = Color(0xFF111111)
    val light = Color(0xFFF4F4F2)
    val orange = Color(0xFFFF8A00)
    val o = 2.dp.toPx()
    when (style) {
        TrainIcon.FRONT -> {
            val w = 18.dp.toPx()
            val h = 22.dp.toPx()
            drawRoundRect(Color.White, Offset(c.x - w / 2 - o, c.y - h / 2 - o), Size(w + 2 * o, h + 2 * o), CornerRadius(6.dp.toPx()))
            drawRoundRect(dark, Offset(c.x - w / 2, c.y - h / 2), Size(w, h), CornerRadius(4.dp.toPx()))
            drawRoundRect(light, Offset(c.x - w / 2 + 3.dp.toPx(), c.y - h / 2 + 3.dp.toPx()), Size(w - 6.dp.toPx(), 8.dp.toPx()), CornerRadius(2.dp.toPx()))
            drawCircle(orange, 2.dp.toPx(), Offset(c.x - w / 4, c.y + h / 2 - 5.dp.toPx()))
            drawCircle(orange, 2.dp.toPx(), Offset(c.x + w / 4, c.y + h / 2 - 5.dp.toPx()))
        }
        TrainIcon.SIDE -> {
            val w = 38.dp.toPx()
            val h = 16.dp.toPx()
            drawRoundRect(Color.White, Offset(c.x - w / 2 - o, c.y - h / 2 - o), Size(w + 2 * o, h + 2 * o), CornerRadius(7.dp.toPx()))
            drawRoundRect(dark, Offset(c.x - w / 2, c.y - h / 2), Size(w, h), CornerRadius(5.dp.toPx()))
            for (k in 0..2) {
                drawRoundRect(light, Offset(c.x - w / 2 + 4.dp.toPx() + k * 10.dp.toPx(), c.y - h / 2 + 3.dp.toPx()), Size(7.dp.toPx(), 5.dp.toPx()), CornerRadius(1.dp.toPx()))
            }
            drawRect(orange, Offset(c.x - w / 2, c.y + 2.dp.toPx()), Size(w, 2.dp.toPx()))
            drawCircle(Color(0xFF444444), 2.5.dp.toPx(), Offset(c.x - 10.dp.toPx(), c.y + h / 2))
            drawCircle(Color(0xFF444444), 2.5.dp.toPx(), Offset(c.x + 10.dp.toPx(), c.y + h / 2))
            val hx = if (headingRight) c.x + w / 2 - 3.dp.toPx() else c.x - w / 2 + 3.dp.toPx()
            drawCircle(orange, 1.8.dp.toPx(), Offset(hx, c.y + h / 2 - 4.dp.toPx()))
        }
    }
}

@Composable
fun TrainIconPicker(lang: AppLang, selected: Int, onSelect: (Int) -> Unit) {
    val names = listOf(
        tr(lang, "Front view", "منظر أمامي"),
        tr(lang, "Side view", "منظر جانبي")
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(tr(lang, "Train icon on the map", "شكل القطار على الخريطة"))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TrainIcon.values().forEachIndexed { i, s ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Canvas(
                        Modifier.size(72.dp, 48.dp).clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFF4F4F2))
                            .border(
                                if (i == selected) 3.dp else 1.dp,
                                if (i == selected) Color(0xFF00D26A) else Color(0xFFBBBBBB),
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { onSelect(i) }
                    ) { drawTrainIcon(s, center, true) }
                    Text(names[i])
                }
            }
        }
    }
}