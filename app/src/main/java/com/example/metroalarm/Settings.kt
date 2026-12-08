package com.example.metroalarm

import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class AppSettings(ctx: Context) {
    private val sp = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var themeMode by mutableIntStateOf(sp.getInt("theme", 0))
        private set
    var dynamicColor by mutableStateOf(sp.getBoolean("dynamic", false))
        private set
    var langOrd by mutableIntStateOf(if (sp.getInt("lang", 0) == 1) 1 else 0)
        private set
    var trainIcon by mutableIntStateOf(sp.getInt("trainIcon", 0))
        private set
    var leadMin by mutableIntStateOf(sp.getInt("lead", 5))
        private set
    var segMin by mutableDoubleStateOf(sp.getFloat("seg", 2f).toDouble())
        private set
    var vibration by mutableIntStateOf(sp.getInt("vib", 1))
        private set
    var snoozeMin by mutableIntStateOf(sp.getInt("snooze", 1))
        private set
    var timetableOn by mutableStateOf(sp.getBoolean("timetable", true))
        private set
    var doorPrompts by mutableStateOf(sp.getBoolean("doors", true))
        private set

    fun updateTheme(v: Int) { themeMode = v; sp.edit().putInt("theme", v).apply() }
    fun updateDynamic(v: Boolean) { dynamicColor = v; sp.edit().putBoolean("dynamic", v).apply() }
    fun updateLang(v: Int) {
        langOrd = if (v == 1) 1 else 0
        sp.edit().putInt("lang", langOrd).apply()
    }
    fun updateTrainIcon(v: Int) { trainIcon = v; sp.edit().putInt("trainIcon", v).apply() }
    fun updateLead(v: Int) { leadMin = v.coerceIn(0, 60); sp.edit().putInt("lead", leadMin).apply() }
    fun updateSeg(v: Double) {
        segMin = v.coerceIn(0.5, 10.0)
        sp.edit().putFloat("seg", segMin.toFloat()).apply()
    }
    fun updateVibration(v: Int) { vibration = v; sp.edit().putInt("vib", v).apply() }
    fun updateSnooze(v: Int) { snoozeMin = v; sp.edit().putInt("snooze", v).apply() }
    fun updateTimetable(v: Boolean) { timetableOn = v; sp.edit().putBoolean("timetable", v).apply() }
    fun updateDoorPrompts(v: Boolean) { doorPrompts = v; sp.edit().putBoolean("doors", v).apply() }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Choice(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, l ->
            if (i == selected) Button(onClick = { onSelect(i) }) { Text(l) }
            else OutlinedButton(onClick = { onSelect(i) }) { Text(l) }
        }
    }
}

@Composable
private fun Stepper(label: String, valueText: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onMinus) { Text("-") }
            Text(valueText, style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = onPlus) { Text("+") }
        }
    }
}

@Composable
fun SettingsScreen(
    s: AppSettings,
    onBack: () -> Unit,
    onResetLearning: () -> Unit,
    onShowIntro: () -> Unit
) {
    val lang = langOf(s.langOrd)
    var confirmReset by remember { mutableStateOf(false) }
    val snoozeOptions = listOf(1, 2, 5)
    val min = tr(lang, "min", "د")

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text(tr(lang, "Back", "رجوع")) }
            Text(tr(lang, "Settings", "الإعدادات"), style = MaterialTheme.typography.headlineMedium)
        }

        SectionTitle(tr(lang, "Appearance", "المظهر"))
        Text(tr(lang, "Theme", "السمة"))
        Choice(
            listOf(tr(lang, "System", "النظام"), tr(lang, "Light", "فاتح"), tr(lang, "Dark", "داكن")),
            s.themeMode
        ) { s.updateTheme(it) }
        if (Build.VERSION.SDK_INT >= 31) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text(tr(lang, "Use wallpaper colors", "استخدام ألوان الخلفية"))
                    Text(
                        tr(lang, "Dynamic color (Android 12 and newer)", "الألوان الديناميكية (أندرويد 12 وما بعده)"),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Switch(checked = s.dynamicColor, onCheckedChange = { s.updateDynamic(it) })
            }
        }
        Text(tr(lang, "Language", "اللغة"))
        Choice(listOf("English", "العربية"), s.langOrd) { s.updateLang(it) }
        TrainIconPicker(lang, s.trainIcon) { s.updateTrainIcon(it) }

        SectionTitle(tr(lang, "Alerts", "التنبيهات"))
        Text(
            tr(
                lang,
                "The alert comes as you approach the station before your exit.",
                "يأتي التنبيه عند اقترابك من المحطة التي تسبق محطة نزولك."
            ),
            style = MaterialTheme.typography.bodySmall
        )
        Stepper(
            tr(lang, "Starting minutes per station", "الدقائق المبدئية لكل محطة"), "%.1f".format(s.segMin),
            onMinus = { s.updateSeg(s.segMin - 0.5) },
            onPlus = { s.updateSeg(s.segMin + 0.5) }
        )
        Text(tr(lang, "Vibration strength", "قوة الاهتزاز"))
        Choice(
            listOf(tr(lang, "Gentle", "خفيف"), tr(lang, "Normal", "عادي"), tr(lang, "Strong", "قوي")),
            s.vibration
        ) { s.updateVibration(it) }
        Text(tr(lang, "Snooze length", "مدة الغفوة"))
        Choice(snoozeOptions.map { "$it $min" }, snoozeOptions.indexOf(s.snoozeMin).coerceAtLeast(0)) {
            s.updateSnooze(snoozeOptions[it])
        }

        SectionTitle(tr(lang, "Features", "المزايا"))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text(tr(lang, "Manual timetable", "الجدول اليدوي"))
                Text(
                    tr(
                        lang,
                        "Type the minutes the platform board shows for the next trains. Stored only on this phone.",
                        "اكتب الدقائق التي تعرضها لوحة الرصيف للقطارات القادمة. تُحفظ على هذا الهاتف فقط."
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Switch(checked = s.timetableOn, onCheckedChange = { s.updateTimetable(it) })
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text(tr(lang, "Door confirmations", "تأكيد الأبواب"))
                Text(
                    tr(
                        lang,
                        "Asks if the doors opened and closed at each station. Improves accuracy.",
                        "يسأل إن كانت الأبواب فُتحت وأُغلقت في كل محطة. يحسّن الدقة."
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Switch(checked = s.doorPrompts, onCheckedChange = { s.updateDoorPrompts(it) })
        }

        SectionTitle(tr(lang, "Learning", "التعلّم"))
        Text(
            tr(
                lang,
                "The app learns your real travel times from stations you confirm. Everything stays on this phone.",
                "يتعلم التطبيق أوقات رحلتك الفعلية من المحطات التي تؤكدها. كل شيء يبقى على هذا الهاتف."
            )
        )
        OutlinedButton(onClick = { confirmReset = true }) {
            Text(tr(lang, "Reset learned times", "مسح الأوقات المتعلَّمة"))
        }

        SectionTitle(tr(lang, "About", "حول التطبيق"))
        Text(
            tr(
                lang,
                "Metro Alarm works fully offline and needs no account. Settings are saved on this phone.",
                "يعمل منبه المترو بدون إنترنت وبدون حساب. تُحفظ الإعدادات على هذا الهاتف."
            )
        )
        OutlinedButton(onClick = onShowIntro) { Text(tr(lang, "Show intro again", "عرض المقدمة مرة أخرى")) }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(tr(lang, "Reset learned times?", "مسح الأوقات المتعلَّمة؟")) },
            text = {
                Text(
                    tr(
                        lang,
                        "This deletes everything the app learned about travel times.",
                        "سيحذف هذا كل ما تعلمه التطبيق عن أوقات الرحلات."
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = { onResetLearning(); confirmReset = false }) {
                    Text(tr(lang, "Reset", "مسح"))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text(tr(lang, "Cancel", "إلغاء")) }
            }
        )
    }
}
