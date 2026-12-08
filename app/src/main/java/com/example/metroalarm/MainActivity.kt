package com.example.metroalarm

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs
import kotlin.math.max

class Selection(
    val startSt: MutableIntState,
    val endSt: MutableIntState
)

class MainActivity : ComponentActivity() {

    companion object {
        private var crashHookInstalled = false
    }

    private var exactOk by mutableStateOf(true)
    private var fullScreenOk by mutableStateOf(true)
    // Pre-release testing build: keep the debug lines and test buttons visible.
    // Set to false (or tie it to a debug build) before a public release.
    private val showTestTools = true
    private var resumeTick by mutableIntStateOf(0)
    private var boardAnswer by mutableStateOf<String?>(null)
    private lateinit var settings: AppSettings

    private fun tripPrefs() = getSharedPreferences("tripnotif", Context.MODE_PRIVATE)
    private fun tm(epoch: Long): String = TimeFmt.time(this, epoch)
    private fun tmSec(epoch: Long): String = TimeFmt.timeSec(this, epoch)

    private fun launchLog(msg: String) {
        val t = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        tripPrefs().edit().putString(
            "launch",
            "$t $msg | saved trip: start=${TripStore.startAt(this) > 0}, arrival=${TripStore.arrivalAt(this) > 0}"
        ).apply()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!crashHookInstalled) {
            crashHookInstalled = true
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, e ->
                try {
                    val where = e.stackTrace.firstOrNull()?.toString() ?: "unknown"
                    tripPrefs().edit().putString(
                        "crash", "${e.javaClass.simpleName}: ${e.message} at $where"
                    ).commit()
                } catch (_: Throwable) {
                }
                previous?.uncaughtException(thread, e)
            }
        }
        launchLog("onCreate (new screen instance, restored=${savedInstanceState != null})")
        boardAnswer = intent?.getStringExtra("boardAnswer")
        enableEdgeToEdge()
        settings = AppSettings(this)
        setContent {
            AppTheme(settings.themeMode, settings.dynamicColor) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Root()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        boardAnswer = intent.getStringExtra("boardAnswer")
        launchLog("onNewIntent (existing screen reused)")
    }

    override fun onResume() {
        super.onResume()
        exactOk = AlarmScheduler.canScheduleExact(this)
        fullScreenOk = Build.VERSION.SDK_INT < 34 ||
                getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
        if (TripStore.startAt(this) <= 0 || TripStore.arrivalAt(this) <= 0) {
            TripNotifier.cancel(this)
        } else {
            TripNotifier.undismiss(this)
        }
        resumeTick += 1
    }

    private fun selPrefs() = getSharedPreferences("selection", Context.MODE_PRIVATE)

    @Composable
    fun Root() {
        var showSettings by rememberSaveable { mutableStateOf(false) }
        var showIntro by rememberSaveable { mutableStateOf(!Onboarding.isDone(this@MainActivity)) }
        val sel = Selection(
            rememberSaveable { mutableIntStateOf(selPrefs().getInt("start", 0)) },
            rememberSaveable { mutableIntStateOf(selPrefs().getInt("end", 5)) }
        )
        BackHandler(enabled = showSettings && !showIntro) { showSettings = false }

        val appLang = langOf(settings.langOrd)
        val rtl = appLang == AppLang.AR
        CompositionLocalProvider(
            LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
        ) {
            Box(Modifier.fillMaxSize().systemBarsPadding()) {
                if (showIntro) {
                    OnboardingScreen(
                        lang = appLang,
                        onDone = {
                            Onboarding.setDone(this@MainActivity)
                            showIntro = false
                        }
                    )
                } else {
                    key(resumeTick, settings.langOrd) {
                        Screen(sel, showSettings) { showSettings = true }
                    }
                    if (showSettings) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            SettingsScreen(
                                s = settings,
                                onBack = { showSettings = false },
                                onResetLearning = { Learning.reset(this@MainActivity) },
                                onShowIntro = {
                                    showSettings = false
                                    showIntro = true
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    private val lineNumbersByStation: Map<String, List<Int>> by lazy {
        Metro.lines.indices
            .flatMap { r -> Metro.lines[r].stations.map { it to Metro.lineNumbers[r] } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, v) -> v.distinct().sorted() }
    }

    private fun lineNumbersOf(name: String): List<Int> = lineNumbersByStation[name] ?: emptyList()

    private fun lineTag(name: String, lang: AppLang): String =
        tr(lang, "Line ", "الخط ") + lineNumbersOf(name).joinToString("/")

    private fun lineDotColor(n: Int): Color = when (n) {
        1 -> Color(0xFF2F4FA3)
        2 -> Color(0xFFE53935)
        else -> Color(0xFF8E3FC0)
    }

    private fun lineSections(n: Int, lang: AppLang): List<Pair<String, List<String>>> = when (n) {
        1 -> listOf(tr(lang, "Line 1", "الخط 1") to Metro.lines[0].stations)
        2 -> listOf(tr(lang, "Line 2", "الخط 2") to Metro.lines[1].stations)
        else -> {
            val a = Metro.lines[2].stations
            val b = Metro.lines[3].stations
            listOf(
                tr(lang, "Line 3 - shared section", "الخط 3 - الجزء المشترك") to a.filter { it in b },
                tr(lang, "Line 3 - Branch A", "الخط 3 - الفرع أ") to a.filter { it !in b },
                tr(lang, "Line 3 - Branch B", "الخط 3 - الفرع ب") to b.filter { it !in a }
            )
        }
    }

    // null = not a line query, 0 = all lines, 1..3 = that line
    private fun parseLineQuery(q: String): Int? {
        val digits = mapOf('٠' to '0', '١' to '1', '٢' to '2', '٣' to '3')
        val s = q.trim().lowercase().map { digits[it] ?: it }.joinToString("").replace(" ", "")
        if (s == "1" || s == "2" || s == "3") return s.toInt()
        for (p in listOf("الخط", "خط", "line", "l")) {
            if (s.startsWith(p)) {
                return when (s.removePrefix(p)) {
                    "" -> if (p == "l") null else 0
                    "1" -> 1
                    "2" -> 2
                    "3" -> 3
                    else -> null
                }
            }
        }
        return null
    }

    @Composable
    fun LineDots(name: String) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            lineNumbersOf(name).forEach { n ->
                Box(Modifier.size(12.dp).background(lineDotColor(n), CircleShape))
            }
        }
    }

    @Composable
    fun StationField(label: String, name: String, lang: AppLang, enabled: Boolean, onClick: () -> Unit) {
        OutlinedCard(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(Names.display(name, lang), style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LineDots(name)
                    Text(lineTag(name, lang), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    @Composable
    fun StationRow(nm: String, lang: AppLang, ctxLine: Int?, onPick: (String) -> Unit) {
        val all = lineNumbersOf(nm)
        val others = all.filter { it != ctxLine }
        val isInterchange = if (ctxLine != null) others.isNotEmpty() else all.size > 1
        ListItem(
            headlineContent = { Text(Names.display(nm, lang)) },
            supportingContent = {
                Text(
                    if (ctxLine != null) {
                        if (isInterchange)
                            tr(lang, "Interchange: change to ", "تبديل إلى ") +
                                    others.joinToString(" / ") { tr(lang, "Line $it", "الخط $it") }
                        else tr(lang, "Regular station", "محطة عادية")
                    } else {
                        lineTag(nm, lang) + (if (isInterchange) tr(lang, " - interchange", " - تبديل") else "")
                    }
                )
            },
            leadingContent = { LineDots(nm) },
            trailingContent = {
                if (isInterchange) {
                    Text(
                        tr(lang, "Interchange", "تبديل"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable { onPick(nm) }
        )
    }

    @Composable
    fun StationDialog(
        title: String,
        all: List<String>,
        lang: AppLang,
        onPick: (String) -> Unit,
        onDismiss: () -> Unit
    ) {
        var q by remember { mutableStateOf("") }
        val lineQuery = remember(q) { parseLineQuery(q) }
        val sections = remember(lineQuery, lang) {
            when (lineQuery) {
                null -> null
                0 -> listOf(1, 2, 3).flatMap { lineSections(it, lang).map { sec -> it to sec } }
                else -> lineSections(lineQuery, lang).map { sec -> lineQuery to sec }
            }
        }
        val matches = remember(q, all) {
            val s = q.trim()
            if (s.isEmpty()) all
            else all.filter {
                it.contains(s, ignoreCase = true) || (Names.arabicOrNull(it)?.contains(s) == true)
            }
        }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
            text = {
                Column {
                    OutlinedTextField(
                        value = q, onValueChange = { q = it }, singleLine = true,
                        label = { Text(tr(lang, "Search name or line", "ابحث بالاسم أو الخط")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(1, 2, 3).forEach { n ->
                            TextButton(onClick = { q = "Line $n" }) { Text(tr(lang, "Line $n", "الخط $n")) }
                        }
                    }
                    LazyColumn(Modifier.heightIn(max = 380.dp)) {
                        if (sections != null) {
                            sections.forEach { (lineNo, sec) ->
                                item {
                                    Text(
                                        sec.first,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp)
                                    )
                                }
                                items(sec.second) { nm -> StationRow(nm, lang, lineNo, onPick) }
                            }
                        } else {
                            items(matches, key = { it }) { nm -> StationRow(nm, lang, null, onPick) }
                            if (matches.isEmpty()) {
                                item {
                                    Text(
                                        tr(lang, "No station found", "لم يتم العثور على محطة"),
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text(tr(lang, "Close", "إغلاق")) } }
        )
    }

    @Composable
    fun BoardDialog(
        nodes: List<PathNode>,
        lang: AppLang,
        onClose: () -> Unit,
        onSaved: () -> Unit
    ) {
        val ctx = this
        val boardStations = remember(nodes) {
            nodes.filterIndexed { k, nd -> k == 0 || nd.changeToRoute != null }
        }
        val texts = remember { mutableStateMapOf<String, String>() }
        val chosen = remember { mutableStateMapOf<String, Int>() }
        var error by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = onClose,
            title = { Text(tr(lang, "Platform board", "لوحة الرصيف")) },
            text = {
                Column(
                    Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(tr(lang, "How it works", "كيف يعمل"), style = MaterialTheme.typography.titleSmall)
                            Text(
                                tr(
                                    lang,
                                    "•  Type the minutes shown on the station board, like 3 7 10 (up to 5 trains). Use 0 if a train is arriving now.",
                                    "•  اكتب الدقائق الظاهرة على لوحة المحطة، مثل 3 7 10 (حتى 5 قطارات). اكتب 0 إذا كان القطار يصل الآن."
                                ),
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                tr(
                                    lang,
                                    "•  Tap the train you will take, then press Save right away.",
                                    "•  اضغط على القطار الذي ستركبه ثم اضغط حفظ فورًا."
                                ),
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                tr(
                                    lang,
                                    "•  Board empty? Leave it blank and the app will estimate. A change between lines is assumed to take about ${Planner.TRANSFER_MIN.toInt()} minutes.",
                                    "•  اللوحة فارغة؟ اتركها فارغة وسيقدّر التطبيق الوقت. يُفترض أن التبديل بين الخطوط يستغرق حوالي ${Planner.TRANSFER_MIN.toInt()} دقائق."
                                ),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    boardStations.forEach { nd ->
                        val key = nd.name
                        val text = texts[key] ?: ""
                        val mins = Timetable.parseMinutes(text)
                        val nowT = System.currentTimeMillis()
                        val savedDep = Timetable.chosenDeparture(ctx, key)
                        val change = nd.changeToRoute
                        val title = if (change != null)
                            tr(
                                lang,
                                "Change at ${Names.display(key, lang)}: take ${routeText(lang, change)}",
                                "التبديل في ${Names.display(key, lang)}: استقل ${routeText(lang, change)}"
                            )
                        else tr(lang, "Start: ${Names.display(key, lang)}", "البداية: ${Names.display(key, lang)}")

                        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        if (savedDep != null) {
                            Text(
                                tr(lang, "Saved: boarding at ${tm(savedDep)}", "تم الحفظ: الركوب عند ${tm(savedDep)}"),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        OutlinedTextField(
                            value = text,
                            onValueChange = { texts[key] = it },
                            singleLine = true,
                            label = {
                                Text(tr(lang, "Minutes for the next trains (up to 5)", "دقائق القطارات القادمة (حتى 5)"))
                            },
                            placeholder = { Text("3 7 10") },
                            supportingText = { Text(tr(lang, "Example: 3 7 10 or 3, 7, 10", "مثال: 3 7 10 أو 3, 7, 10")) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (text.isBlank()) {
                            Text(
                                tr(
                                    lang,
                                    "Nothing on the board? Leave this blank and the app uses its own estimate.",
                                    "لا شيء على اللوحة؟ اترك هذا فارغًا وسيستخدم التطبيق تقديره."
                                ),
                                style = MaterialTheme.typography.bodySmall
                            )
                        } else if (mins.isEmpty()) {
                            Text(
                                tr(lang, "Enter whole minutes like 3 7 10.", "أدخل دقائق كاملة مثل 3 7 10."),
                                color = MaterialTheme.colorScheme.error
                            )
                        } else {
                            Text(
                                tr(lang, "Tap the train you will take:", "اضغط على القطار الذي ستركبه:"),
                                style = MaterialTheme.typography.bodySmall
                            )
                            mins.forEachIndexed { i, m ->
                                Row(
                                    Modifier.fillMaxWidth().clickable { chosen[key] = i },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(selected = (chosen[key] ?: 0) == i, onClick = { chosen[key] = i })
                                    Text(
                                        tr(
                                            lang,
                                            "Train ${i + 1}: in $m min, at ${tm(nowT + m * 60_000L)}",
                                            "القطار ${i + 1}: بعد $m د، عند ${tm(nowT + m * 60_000L)}"
                                        )
                                    )
                                }
                            }
                        }
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val now = System.currentTimeMillis()
                    var bad: String? = null
                    for (nd in boardStations) {
                        val t = (texts[nd.name] ?: "").trim()
                        if (t.isEmpty()) continue
                        val mins = Timetable.parseMinutes(t)
                        if (mins.isEmpty()) { bad = nd.name; break }
                        val epochs = mins.map { now + it * 60_000L }
                        Timetable.boardSet(ctx, nd.name, epochs, (chosen[nd.name] ?: 0).coerceIn(0, epochs.lastIndex))
                    }
                    if (bad != null) {
                        error = tr(
                            lang,
                            "Check the minutes for ${Names.display(bad, lang)}.",
                            "تحقق من الدقائق في ${Names.display(bad, lang)}."
                        )
                    } else {
                        onSaved()
                    }
                }) { Text(tr(lang, "Save", "حفظ")) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { Timetable.clear(ctx); onSaved() }) {
                        Text(tr(lang, "Clear all", "مسح الكل"))
                    }
                    TextButton(onClick = onClose) { Text(tr(lang, "Cancel", "إلغاء")) }
                }
            }
        )
    }

    @Composable
    fun Screen(sel: Selection, settingsOpen: Boolean, onOpenSettings: () -> Unit) {
        val ctx = this
        val lang = langOf(settings.langOrd)
        fun L(en: String, ar: String): String = tr(lang, en, ar)

        var startSt by sel.startSt
        var endSt by sel.endSt
        var pickerFor by remember { mutableIntStateOf(0) }
        var confirmEnd by remember { mutableStateOf(false) }
        var showBoard by remember { mutableStateOf(false) }
        var ttTick by remember { mutableIntStateOf(0) }
        var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

        var arrivalAt by remember { mutableLongStateOf(TripStore.arrivalAt(ctx)) }
        var startAt by remember { mutableLongStateOf(TripStore.startAt(ctx)) }
        var tLine by remember { mutableIntStateOf(TripStore.tripLine(ctx)) }
        var tFrom by remember { mutableIntStateOf(TripStore.tripFrom(ctx)) }
        var tTo by remember { mutableIntStateOf(TripStore.tripTo(ctx)) }
        var anchorIdx by remember { mutableIntStateOf(TripStore.anchorIdx(ctx)) }
        var anchorT by remember { mutableLongStateOf(TripStore.anchorTime(ctx)) }
        var anchorConf by remember { mutableStateOf(TripStore.anchorConfirmed(ctx)) }
        var tDef by remember { mutableDoubleStateOf(TripStore.defSeg(ctx).toDouble()) }
        var learnStats by remember { mutableStateOf(Learning.stats(ctx)) }
        var legs by remember { mutableStateOf(Planner.decode(TripStore.legs(ctx))) }
        var legIdx by remember { mutableIntStateOf(TripStore.legIdx(ctx)) }

        var boardPending by remember { mutableStateOf(TripStore.boardPending(ctx)) }
        var showBoardAsk by remember { mutableStateOf(false) }
        var doorState by remember { mutableIntStateOf(TripStore.doorState(ctx)) }
        var doorIdx by remember { mutableIntStateOf(TripStore.doorIdx(ctx)) }
        var doorT by remember { mutableLongStateOf(TripStore.doorTime(ctx)) }
        var doorDismissed by remember { mutableIntStateOf(-1) }
        var arrivalAsked by remember { mutableLongStateOf(0L) }

        LaunchedEffect(settingsOpen) {
            if (!settingsOpen) learnStats = Learning.stats(ctx)
        }

        val allStations = remember { Metro.lines.flatMap { it.stations }.distinct() }

        var status by remember {
            val a = TripStore.alarmAt(ctx)
            val trip = TripStore.arrivalAt(ctx)
            mutableStateOf(
                when {
                    TripStore.startAt(ctx) > 0 && TripStore.boardPending(ctx) ->
                        L("Waiting for you to board the train...", "في انتظار ركوبك القطار...")
                    TripStore.startAt(ctx) > 0 && trip > 0 ->
                        L("Trip in progress. Next exit at ${tmSec(trip)}", "الرحلة جارية. النزول التالي عند ${tmSec(trip)}")
                    a > System.currentTimeMillis() ->
                        L("Alert already set for ${tmSec(a)}", "تم ضبط التنبيه عند ${tmSec(a)}")
                    else -> L("Not started", "لم تبدأ")
                }
            )
        }

        val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
        LaunchedEffect(Unit) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        val sIdx = startSt.coerceIn(0, allStations.lastIndex)
        val eIdx = endSt.coerceIn(0, allStations.lastIndex)
        val pickedStart = allStations[sIdx]
        val pickedEnd = allStations[eIdx]
        val previewPlan = remember(pickedStart, pickedEnd) { Planner.plan(pickedStart, pickedEnd) }

        val tripActive = startAt > 0 && arrivalAt > 0 && tLine in Metro.lines.indices
        val live = tripActive && !boardPending
        val tripStartName = legs.firstOrNull()?.let { Metro.lines[it.route].stations[it.from] }
        val tripEndName = legs.lastOrNull()?.let { Metro.lines[it.route].stations[it.to] }
        val startName = if (tripActive && tripStartName != null) tripStartName else pickedStart
        val endName = if (tripActive && tripEndName != null) tripEndName else pickedEnd

        val shownLegs: List<Leg> = if (tripActive) {
            if (legs.isNotEmpty()) legs else listOf(Leg(tLine, tFrom, tTo))
        } else {
            previewPlan ?: emptyList()
        }
        val pathNodes = remember(shownLegs) { TripPath.build(shownLegs) }
        val mapLegIdx = if (tripActive && shownLegs.isNotEmpty()) legIdx.coerceIn(0, shownLegs.lastIndex) else 0
        val totalStops = shownLegs.sumOf { abs(it.to - it.from) }
        val changes = (shownLegs.size - 1).coerceAtLeast(0)

        val boardStart = pathNodes.firstOrNull()?.name
        val boardDep = remember(ttTick, resumeTick, boardStart) {
            boardStart?.let { Timetable.chosenDeparture(ctx, it) }
        }
        val missedNow = live && nowMs >= arrivalAt + MISSED_GRACE_MS - 5_000

        fun etaFor(route: Int, aIdx: Int, aT: Long, dest: Int): Long =
            Timetable.etaTo(
                ctx, Metro.lines[route].stations,
                aIdx.coerceIn(0, Metro.lines[route].stations.lastIndex),
                aT, dest, tDef, Timetable.all(ctx)
            )

        fun nextLegStartTime(after: Long, nextLeg: Leg): Long {
            val name = Metro.lines[nextLeg.route].stations[nextLeg.from]
            val dep = Timetable.chosenDeparture(ctx, name)
            return if (dep != null && dep >= after) dep else after + (Planner.TRANSFER_MIN * 60_000).toLong()
        }

        fun finalEta(arrival: Long): Long {
            var t = arrival
            for (k in legIdx + 1 until legs.size) {
                val l = legs[k]
                val startT = nextLegStartTime(t, l)
                t = etaFor(l.route, l.from, startT, l.to)
            }
            return t
        }

        fun refreshNotification() {
            if (boardPending || startAt <= 0 || arrivalAt <= 0 || tLine !in Metro.lines.indices) return
            val useLegs = if (legs.isEmpty()) listOf(Leg(tLine, tFrom, tTo)) else legs
            val useIdx = if (legs.isEmpty()) 0 else legIdx.coerceIn(0, useLegs.lastIndex)
            val st = Metro.lines[tLine].stations
            val dir = if (tTo >= tFrom) 1 else -1
            val pos = Timetable.posAt(
                ctx, st, anchorIdx.coerceIn(0, st.lastIndex), anchorT, dir,
                System.currentTimeMillis(), tDef, Timetable.all(ctx)
            )
            TripNotifier.update(ctx, useLegs, useIdx, pos, arrivalAt, lang)
        }

        fun scheduleFor(arrival: Long) {
            val now = System.currentTimeMillis()
            val st = Metro.lines[tLine].stations
            val alertT = Timetable.alertAt(
                ctx, st, anchorIdx.coerceIn(0, st.lastIndex), anchorT, tTo, tDef, Timetable.all(ctx)
            )
            val curLeg = if (legs.isEmpty()) 0 else legIdx
            val already = TripStore.alerted(ctx) == curLeg
            var scheduled = true
            var alarmAt = TripStore.alarmAt(ctx)
            if (already && alertT <= now) {
                TripStore.save(ctx, alarmAt, arrival)
            } else {
                if (already) TripStore.setAlerted(ctx, -1)
                alarmAt = maxOf(alertT, now + 5_000)
                scheduled = AlarmScheduler.schedule(ctx, alarmAt, arrival)
                TripStore.save(ctx, alarmAt, arrival)
            }
            status = if (scheduled) {
                var s = L(
                    "Next stop to leave at ~ ${tmSec(arrival)}",
                    "النزول التالي عند ~ ${tmSec(arrival)}"
                )
                if (alarmAt > now) s += L("\nAlert at ${tmSec(alarmAt)}", "\nالتنبيه عند ${tmSec(alarmAt)}")
                if (legs.size > 1) s += L(
                    "\nFinal arrival ~ ${tmSec(finalEta(arrival))}",
                    "\nالوصول النهائي ~ ${tmSec(finalEta(arrival))}"
                )
                s
            } else {
                L(
                    "Exact alarms are not allowed, so the vibration alert will not ring. Use the card above to enable them.\nNext stop at ~ ${tmSec(arrival)}",
                    "المنبهات الدقيقة غير مسموحة، لذلك لن يعمل تنبيه الاهتزاز. استخدم البطاقة أعلاه لتفعيلها.\nالمحطة التالية عند ~ ${tmSec(arrival)}"
                )
            }
            refreshNotification()
            TripNotifier.scheduleMissedCheck(ctx, arrival)
        }

        fun recomputeArrival() {
            if (!tripActive) return
            val curStart = Metro.lines[tLine].stations[tFrom.coerceIn(0, Metro.lines[tLine].stations.lastIndex)]
            val dep = Timetable.chosenDeparture(ctx, curStart)
            if (dep != null && anchorIdx == tFrom && !anchorConf) {
                anchorT = dep
                TripStore.saveAnchor(ctx, anchorIdx, anchorT, anchorConf)
            }
            arrivalAt = etaFor(tLine, anchorIdx, anchorT, tTo)
            nowMs = System.currentTimeMillis()
            if (boardPending) {
                TripStore.save(ctx, 0L, arrivalAt)
            } else {
                TripNotifier.reset(ctx)
                scheduleFor(arrivalAt)
            }
        }

        fun endTrip(msg: String) {
            AlarmScheduler.cancel(ctx)
            TripStore.save(ctx, 0L, 0L)
            TripStore.saveTrip(ctx, 0L, -1, 0, 0, tDef.toFloat())
            TripStore.saveLegs(ctx, "", 0)
            Timetable.clear(ctx)
            ttTick += 1
            arrivalAt = 0; startAt = 0; tLine = -1
            legs = emptyList(); legIdx = 0
            anchorConf = false
            boardPending = false; showBoardAsk = false
            doorState = 0; doorIdx = 0; doorT = 0L
            arrivalAsked = 0L
            TripNotifier.cancel(ctx)
            status = msg
        }

        fun stillOnTrain(minutes: Int) {
            val now = System.currentTimeMillis()
            val newArrival = max(arrivalAt, now) + minutes * 60_000L
            val delta = newArrival - arrivalAt
            arrivalAt = newArrival
            anchorT += delta
            TripStore.saveAnchor(ctx, anchorIdx, anchorT, anchorConf)
            nowMs = now
            TripNotifier.reset(ctx)
            scheduleFor(newArrival)
        }

        fun onPick(idx: Int, learn: Boolean = true) {
            val st = Metro.lines[tLine].stations
            val dir = if (tTo >= tFrom) 1 else -1
            val now = System.currentTimeMillis()
            var note = ""
            if (learn && anchorConf && dir * (idx - anchorIdx) > 0) {
                val ok = Learning.observe(ctx, st, anchorIdx, idx, (now - anchorT) / 60000.0)
                note = if (ok) L("\nLearned from this checkpoint.", "\nتم التعلم من هذه النقطة.")
                else L("\nThat timing looked unusual, so it was not learned.", "\nبدا هذا التوقيت غير معتاد فلم يتم التعلم منه.")
                learnStats = Learning.stats(ctx)
            }
            if (dir * (tTo - idx) > 0) {
                anchorIdx = idx; anchorT = now; anchorConf = true
                TripStore.saveAnchor(ctx, idx, now, true)
                arrivalAt = etaFor(tLine, idx, now, tTo)
                nowMs = now
                TripNotifier.reset(ctx)
                scheduleFor(arrivalAt)
                status += L(
                    "\nPosition confirmed: ${Names.display(st[idx], lang)}$note",
                    "\nتم تأكيد الموقع: ${Names.display(st[idx], lang)}$note"
                )
            } else if (idx == tTo && legIdx < legs.lastIndex) {
                val next = legs[legIdx + 1]
                val nextSt = Metro.lines[next.route].stations
                legIdx += 1
                tLine = next.route; tFrom = next.from; tTo = next.to
                anchorIdx = next.from
                anchorT = nextLegStartTime(now, next)
                anchorConf = false
                arrivalAt = etaFor(next.route, next.from, anchorT, next.to)
                TripStore.saveLeg(ctx, legIdx, next.route, next.from, next.to, anchorIdx, anchorT, false)
                nowMs = now
                TripNotifier.reset(ctx)
                scheduleFor(arrivalAt)
                status = L(
                    "Change here: take ${routeText(lang, next.route)} toward ${Names.display(nextSt[next.to], lang)}.\n" +
                            "Your next train leaves at about ${tm(anchorT)}.\n" + status + note,
                    "بدّل هنا: استقل ${routeText(lang, next.route)} باتجاه ${Names.display(nextSt[next.to], lang)}.\n" +
                            "يغادر قطارك التالي حوالي ${tm(anchorT)}.\n" + status + note
                )
            } else if (idx == tTo) {
                endTrip(L("You have arrived. Trip ended.$note", "لقد وصلت. انتهت الرحلة.$note"))
            } else {
                anchorIdx = idx; anchorT = now; anchorConf = true
                TripStore.saveAnchor(ctx, idx, now, true)
                status = L("You passed your exit station.$note", "لقد تجاوزت محطة نزولك.$note")
            }
        }

        fun onPickPath(legI: Int, idx: Int) {
            if (legs.isEmpty() || legI == legIdx) {
                onPick(idx)
                return
            }
            if (legI < legIdx) {
                status = L("You have already passed that part of the trip.", "لقد تجاوزت هذا الجزء من الرحلة.")
                return
            }
            val target = legs[legI]
            val tst = Metro.lines[target.route].stations
            val now = System.currentTimeMillis()
            legIdx = legI
            tLine = target.route; tFrom = target.from; tTo = target.to
            anchorIdx = idx; anchorT = now; anchorConf = true
            arrivalAt = etaFor(target.route, idx, now, target.to)
            TripStore.saveLeg(ctx, legIdx, target.route, target.from, target.to, idx, now, true)
            nowMs = now
            TripNotifier.reset(ctx)
            scheduleFor(arrivalAt)
            status = L(
                "Position confirmed: ${Names.display(tst[idx], lang)}\n$status",
                "تم تأكيد الموقع: ${Names.display(tst[idx], lang)}\n$status"
            )
        }

        fun confirmBoarded() {
            if (!boardPending) return
            val now = System.currentTimeMillis()
            boardPending = false
            showBoardAsk = false
            TripStore.saveBoard(ctx, false)
            anchorT = now
            anchorConf = false
            TripStore.saveAnchor(ctx, anchorIdx, now, false)
            arrivalAt = etaFor(tLine, anchorIdx, now, tTo)
            nowMs = now
            TripNotifier.cancelBoardPrompt(ctx)
            TripNotifier.reset(ctx)
            scheduleFor(arrivalAt)
        }

        fun cancelBoarding() {
            endTrip(L("Cancelled. You did not board.", "تم الإلغاء. لم تركب القطار."))
        }

        fun onDoorOpen(idx: Int) {
            val st = Metro.lines[tLine].stations
            val now = System.currentTimeMillis()
            val dir = if (tTo >= tFrom) 1 else -1
            if (doorState == 2 && dir * (idx - doorIdx) > 0) {
                Learning.observeTravel(ctx, st, doorIdx, idx, (now - doorT) / 60000.0)
            }
            onPick(idx, false)
            if (startAt > 0) {
                doorState = 1
                doorIdx = anchorIdx
                doorT = now
                TripStore.saveDoor(ctx, 1, doorIdx, now)
                learnStats = Learning.stats(ctx)
            }
        }

        fun onDoorClose() {
            if (doorState != 1 || tLine !in Metro.lines.indices) return
            val st = Metro.lines[tLine].stations
            val idx = doorIdx.coerceIn(0, st.lastIndex)
            val now = System.currentTimeMillis()
            Learning.observeDwell(ctx, st[idx], (now - doorT) / 60000.0)
            anchorIdx = idx
            anchorT = now - (Learning.dwell(ctx, st[idx]) * 60_000).toLong()
            anchorConf = true
            TripStore.saveAnchor(ctx, anchorIdx, anchorT, true)
            arrivalAt = etaFor(tLine, anchorIdx, anchorT, tTo)
            nowMs = now
            TripNotifier.reset(ctx)
            scheduleFor(arrivalAt)
            doorState = 2
            TripStore.saveDoor(ctx, 2, idx, now)
            learnStats = Learning.stats(ctx)
        }

        fun finishNow() {
            if (legs.size > 1 && legIdx < legs.lastIndex) {
                endTrip(L("Trip ended. You have arrived.", "انتهت الرحلة. لقد وصلت."))
            } else {
                onPick(tTo, false)
            }
        }

        LaunchedEffect(boardAnswer) {
            val a = boardAnswer
            if (a != null) {
                if (a == "yes" && boardPending) confirmBoarded()
                boardAnswer = null
            }
        }

        fun legText(i: Int, l: Leg): String {
            val st = Metro.lines[l.route].stations
            val mark = if (tripActive && i == legIdx) "> " else ""
            return "$mark${routeText(lang, l.route)}: ${Names.display(st[l.from], lang)} " +
                    L("to", "إلى") + " ${Names.display(st[l.to], lang)}"
        }

        LaunchedEffect(tripActive) {
            var ticks = 0
            while (tripActive) {
                val visible = this@MainActivity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                if (visible) nowMs = System.currentTimeMillis()
                if (!boardPending && (!visible || ticks % 6 == 0)) refreshNotification()
                ticks++
                delay(if (visible) 5_000L else 30_000L)
            }
        }

        val diagText = remember(nowMs, resumeTick) { TripNotifier.lastDiag(ctx) }
        val launchText = remember(resumeTick) { tripPrefs().getString("launch", "-") ?: "-" }
        val crashText = remember(resumeTick) { tripPrefs().getString("crash", "none") ?: "none" }

        val promptsOn = settings.doorPrompts && live
        val stationsNow = if (live) Metro.lines[tLine].stations else emptyList()
        val modelState = remember(nowMs, live, anchorIdx, anchorT, tLine, tFrom, tTo, tDef) {
            if (live && stationsNow.isNotEmpty())
                Timetable.stateAt(
                    ctx, stationsNow, anchorIdx.coerceIn(0, stationsNow.lastIndex), anchorT,
                    if (tTo >= tFrom) 1 else -1, nowMs, tDef, Timetable.all(ctx)
                )
            else (0f to -1)
        }
        val dwellIdx = modelState.second
        val doorName = stationsNow.getOrNull(doorIdx)?.let { Names.display(it, lang) } ?: ""
        val dwellName = stationsNow.getOrNull(dwellIdx)?.let { Names.display(it, lang) } ?: ""
        val askOpen = promptsOn && doorState != 1 && dwellIdx >= 0 && dwellIdx != doorDismissed &&
                !(doorState == 2 && doorIdx == dwellIdx) && (anchorConf || dwellIdx != anchorIdx)

        Column(
            Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    L("Metro Alarm", "منبه المترو"),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = onOpenSettings) { Text(L("Settings", "الإعدادات")) }
            }

            if (!exactOk) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            L("Why does the app need exact alarms?", "لماذا يحتاج التطبيق إلى المنبهات الدقيقة؟"),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            L(
                                "Your alert has to go off at a precise moment, just before the station before your exit. " +
                                        "Without this permission, Android can delay the alert by several minutes to save battery, " +
                                        "and you could miss your station. The app uses it only to time your alert. " +
                                        "Nothing leaves your phone.",
                                "يجب أن يرن التنبيه في لحظة دقيقة، قبل المحطة التي تسبق محطة نزولك مباشرة. " +
                                        "بدون هذا الإذن قد يؤخر أندرويد التنبيه عدة دقائق لتوفير البطارية، " +
                                        "وقد تفوتك محطتك. يستخدمه التطبيق لضبط وقت التنبيه فقط. " +
                                        "لا شيء يغادر هاتفك."
                            )
                        )
                        Button(onClick = {
                            if (Build.VERSION.SDK_INT >= 31)
                                startActivity(
                                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))
                                )
                        }) { Text(L("Allow exact alarms", "السماح بالمنبهات الدقيقة")) }
                    }
                }
            }

            if (!fullScreenOk) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            L("Show the alert over the lock screen", "إظهار التنبيه فوق شاشة القفل"),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            L(
                                "Without this permission the alert only appears as a notification and does not wake the screen. " +
                                        "The vibration still works.",
                                "بدون هذا الإذن يظهر التنبيه كإشعار فقط ولا يوقظ الشاشة. " +
                                        "يستمر الاهتزاز في العمل."
                            )
                        )
                        Button(onClick = {
                            if (Build.VERSION.SDK_INT >= 34)
                                startActivity(
                                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName"))
                                )
                        }) { Text(L("Allow full-screen alerts", "السماح بالتنبيهات بملء الشاشة")) }
                    }
                }
            }

            if (missedNow) {
                val st = Metro.lines[tLine].stations
                val d = if (tTo >= tFrom) 1 else -1
                val exitN = Names.display(st[tTo.coerceIn(0, st.lastIndex)], lang)
                val nextN = st.getOrNull(tTo + d)?.let { Names.display(it, lang) }
                val isLastLeg = legs.isEmpty() || legIdx >= legs.lastIndex
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (isLastLeg) L("You may have missed $exitN", "ربما فاتتك محطة $exitN")
                            else L("You may have missed your change at $exitN", "ربما فاتك التبديل في $exitN"),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            L("The estimated arrival has passed.", "تجاوز وقت الوصول المتوقع.") +
                                    (if (nextN != null) L(" The next stop is $nextN.", " المحطة التالية هي $nextN.") else "") +
                                    L(
                                        " Tap your real station on the map to correct the position, or choose below.",
                                        " اضغط على محطتك الحقيقية في الخريطة لتصحيح الموقع، أو اختر أدناه."
                                    )
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { stillOnTrain(3) }) {
                                Text(L("Still on train (+3 min)", "ما زلت في القطار (+3 د)"))
                            }
                            OutlinedButton(onClick = {
                                endTrip(L("I got off. Trip ended.", "نزلت. انتهت الرحلة."))
                            }) { Text(L("I got off", "نزلت")) }
                        }
                    }
                }
            }

            if (boardPending) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(L("Did you board the train?", "هل ركبت القطار؟"), style = MaterialTheme.typography.titleMedium)
                        Text(
                            L(
                                "The trip starts counting when you confirm you are on board.",
                                "تبدأ الرحلة بالعدّ عند تأكيدك أنك على متن القطار."
                            )
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { confirmBoarded() }) {
                                Text(L("Yes, I'm on board", "نعم، أنا على متن القطار"))
                            }
                            OutlinedButton(onClick = { cancelBoarding() }) { Text(L("I won't board", "لن أركب")) }
                        }
                    }
                }
            }

            if (promptsOn && doorState == 1) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            L("Doors open at $doorName", "الأبواب مفتوحة في $doorName"),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(L("Tap when the doors close.", "اضغط عند إغلاق الأبواب."))
                        Button(onClick = { onDoorClose() }) { Text(L("Doors closed", "أُغلقت الأبواب")) }
                    }
                }
            } else if (askOpen) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            L("Are you at $dwellName?", "هل أنت في $dwellName؟"),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(L("Did the doors open?", "هل فُتحت الأبواب؟"))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onDoorOpen(dwellIdx) }) { Text(L("Doors opened", "فُتحت الأبواب")) }
                            OutlinedButton(onClick = { doorDismissed = dwellIdx }) { Text(L("Not here", "ليس هنا")) }
                        }
                    }
                }
            }

            StationField(L("Start station", "محطة البداية"), startName, lang, enabled = !tripActive) { pickerFor = 1 }
            StationField(L("Exit station", "محطة النزول"), endName, lang, enabled = !tripActive) { pickerFor = 2 }
            Text(
                if (tripActive) L(
                    "Trip in progress. End the trip to choose different stations.",
                    "الرحلة جارية. أنهِ الرحلة لاختيار محطات مختلفة."
                ) else L(
                    "The app works out the lines and any changes for you.",
                    "يحدد التطبيق الخطوط وأي تبديل تلقائيًا."
                ),
                style = MaterialTheme.typography.bodySmall
            )

            if (pickerFor == 1) {
                StationDialog(
                    title = L("Start station", "محطة البداية"),
                    all = allStations, lang = lang,
                    onPick = { nm ->
                        val i = allStations.indexOf(nm).coerceAtLeast(0)
                        startSt = i
                        selPrefs().edit().putInt("start", i).apply()
                        pickerFor = 0
                    },
                    onDismiss = { pickerFor = 0 }
                )
            } else if (pickerFor == 2) {
                StationDialog(
                    title = L("Exit station", "محطة النزول"),
                    all = allStations, lang = lang,
                    onPick = { nm ->
                        val i = allStations.indexOf(nm).coerceAtLeast(0)
                        endSt = i
                        selPrefs().edit().putInt("end", i).apply()
                        pickerFor = 0
                    },
                    onDismiss = { pickerFor = 0 }
                )
            }

            if (shownLegs.isEmpty()) {
                Text(L("Choose two different stations.", "اختر محطتين مختلفتين."))
            } else {
                Text(
                    L(
                        "Route: $totalStops stops, $changes change" + (if (changes == 1) "" else "s"),
                        "المسار: $totalStops محطات، $changes تبديل"
                    ),
                    style = MaterialTheme.typography.titleSmall
                )
                shownLegs.forEachIndexed { i, l ->
                    Text(legText(i, l), style = MaterialTheme.typography.bodyMedium)
                }
            }

            if (settings.timetableOn && shownLegs.isNotEmpty()) {
                OutlinedButton(onClick = { showBoard = true }) {
                    Text(
                        if (boardDep != null)
                            L("Platform board (train at ${tm(boardDep)})", "لوحة الرصيف (القطار عند ${tm(boardDep)})")
                        else L("Platform board", "لوحة الرصيف")
                    )
                }
            }
            if (showBoard) {
                BoardDialog(
                    nodes = pathNodes,
                    lang = lang,
                    onClose = { showBoard = false },
                    onSaved = {
                        showBoard = false
                        ttTick += 1
                        recomputeArrival()
                    }
                )
            }

            Text(
                L(
                    "Alert as you approach the station before your exit. Starting guess ${"%.1f".format(settings.segMin)} min per station (change in Settings)",
                    "التنبيه عند الاقتراب من المحطة التي تسبق محطة نزولك. التقدير المبدئي ${"%.1f".format(settings.segMin)} د لكل محطة (يمكن تغييره من الإعدادات)"
                ),
                style = MaterialTheme.typography.bodySmall
            )

            if (!tripActive) {
                Button(
                    onClick = {
                        previewPlan?.let { plan ->
                            val seg = settings.segMin
                            val now = System.currentTimeMillis()
                            val first = plan[0]
                            val firstName = Metro.lines[first.route].stations[first.from]
                            val dep = Timetable.chosenDeparture(ctx, firstName)
                            val t0 = if (dep != null && dep > now - 5 * 60_000L) dep else now
                            tDef = seg
                            legs = plan; legIdx = 0
                            tLine = first.route; tFrom = first.from; tTo = first.to
                            startAt = now
                            anchorIdx = first.from; anchorT = t0; anchorConf = false
                            arrivalAt = etaFor(first.route, first.from, t0, first.to)
                            nowMs = now
                            TripStore.saveTrip(ctx, now, first.route, first.from, first.to, seg.toFloat())
                            TripStore.saveAnchor(ctx, first.from, t0, false)
                            TripStore.saveLegs(ctx, Planner.encode(plan), 0)
                            TripStore.saveBoard(ctx, true)
                            TripStore.save(ctx, 0L, arrivalAt)
                            boardPending = true
                            showBoardAsk = true
                            doorState = 0; doorIdx = 0; doorT = 0L
                            arrivalAsked = 0L
                            TripNotifier.reset(ctx)
                            TripNotifier.postBoardPrompt(ctx, lang, Names.display(firstName, lang))
                            status = L(
                                "Waiting for you to board the train...",
                                "في انتظار ركوبك القطار..."
                            )
                        }
                    },
                    enabled = previewPlan != null,
                    modifier = Modifier.fillMaxWidth().height(64.dp)
                ) { Text(L("I'm on the train", "أنا في القطار")) }
            } else {
                if (live) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            arrivalAt -= 60_000; anchorT -= 60_000
                            TripStore.saveAnchor(ctx, anchorIdx, anchorT, anchorConf)
                            scheduleFor(arrivalAt)
                        }) { Text(L("-1 min", "-1 د")) }
                        OutlinedButton(onClick = {
                            arrivalAt += 60_000; anchorT += 60_000
                            TripStore.saveAnchor(ctx, anchorIdx, anchorT, anchorConf)
                            scheduleFor(arrivalAt)
                        }) { Text(L("+1 min", "+1 د")) }
                    }
                    OutlinedButton(
                        onClick = { finishNow() },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(L("I've arrived at my destination", "وصلت إلى وجهتي")) }
                    if (showTestTools) {
                        OutlinedButton(onClick = {
                            val now = System.currentTimeMillis()
                            val newArrival = now + 10_000 - MISSED_GRACE_MS
                            val delta = newArrival - arrivalAt
                            arrivalAt = newArrival
                            anchorT += delta
                            TripStore.saveAnchor(ctx, anchorIdx, anchorT, anchorConf)
                            TripStore.save(ctx, TripStore.alarmAt(ctx), newArrival)
                            TripNotifier.reset(ctx)
                            TripNotifier.scheduleMissedCheck(ctx, newArrival)
                            status = L(
                                "Missed-stop test: leave the app or lock the phone and wait about 10 seconds.",
                                "اختبار المحطة الفائتة: اترك التطبيق أو اقفل الهاتف وانتظر حوالي 10 ثوانٍ."
                            )
                        }) { Text(L("Test missed-stop alert (10 s)", "اختبار تنبيه المحطة الفائتة (10 ث)")) }
                    }
                }
                Button(
                    onClick = { confirmEnd = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.fillMaxWidth().height(56.dp)
                ) { Text(L("End trip", "إنهاء الرحلة")) }
            }

            if (confirmEnd) {
                AlertDialog(
                    onDismissRequest = { confirmEnd = false },
                    title = { Text(L("End this trip?", "إنهاء هذه الرحلة؟")) },
                    text = {
                        Text(
                            L(
                                "This cancels the alert and clears the trip and any platform board times. Learned travel times are kept.",
                                "سيلغي هذا التنبيه ويمسح الرحلة وأي أوقات من لوحة الرصيف. تبقى الأوقات المتعلَّمة محفوظة."
                            )
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { confirmEnd = false; endTrip(L("Trip ended.", "انتهت الرحلة.")) }) {
                            Text(L("End trip", "إنهاء الرحلة"))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmEnd = false }) { Text(L("Keep going", "متابعة")) }
                    }
                )
            }

            if (boardPending && showBoardAsk) {
                AlertDialog(
                    onDismissRequest = { showBoardAsk = false },
                    title = { Text(L("Did you board the train?", "هل ركبت القطار؟")) },
                    text = {
                        Text(
                            L(
                                "Your trip starts counting when you confirm. Choose \"Not yet\" if you are still on the platform.",
                                "تبدأ رحلتك بالعدّ عند التأكيد. اختر \"ليس بعد\" إذا كنت ما زلت على الرصيف."
                            )
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { confirmBoarded() }) { Text(L("Yes, I'm on board", "نعم، أنا على متن القطار")) }
                    },
                    dismissButton = {
                        Row {
                            TextButton(onClick = { showBoardAsk = false }) { Text(L("Not yet", "ليس بعد")) }
                            TextButton(onClick = { cancelBoarding() }) { Text(L("I won't board", "لن أركب")) }
                        }
                    }
                )
            }

            if (live && arrivalAt > 0 && nowMs >= arrivalAt && arrivalAsked != arrivalAt) {
                val st = Metro.lines[tLine].stations
                val exitN = Names.display(st[tTo.coerceIn(0, st.lastIndex)], lang)
                val isLastLeg = legs.isEmpty() || legIdx >= legs.lastIndex
                AlertDialog(
                    onDismissRequest = { arrivalAsked = arrivalAt },
                    title = {
                        Text(
                            if (isLastLeg) L("Have you arrived?", "هل وصلت؟")
                            else L("Time to change lines?", "هل حان وقت التبديل؟")
                        )
                    },
                    text = {
                        Text(
                            L(
                                "The app estimates you are at $exitN now. Is that right?",
                                "يقدّر التطبيق أنك في $exitN الآن. هل هذا صحيح؟"
                            )
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { arrivalAsked = arrivalAt; onPick(tTo) }) {
                            Text(L("Yes, I'm here", "نعم، أنا هنا"))
                        }
                    },
                    dismissButton = {
                        Row {
                            TextButton(onClick = { arrivalAsked = arrivalAt; stillOnTrain(1) }) {
                                Text(L("Not yet (+1 min)", "ليس بعد (+1 د)"))
                            }
                            TextButton(onClick = {
                                arrivalAsked = arrivalAt
                                status = L(
                                    "Tap your real station on the map to correct the position.",
                                    "اضغط على محطتك الفعلية في الخريطة لتصحيح الموقع."
                                )
                            }) { Text(L("I'm elsewhere", "أنا في مكان آخر")) }
                        }
                    }
                )
            }

            // Only offered when no trip is active: the test alert shares the real alarm's slot and
            // would replace it, and firing it would mark the current leg as already alerted.
            if (showTestTools && !tripActive) {
                OutlinedButton(onClick = {
                    status = if (AlarmScheduler.schedule(ctx, System.currentTimeMillis() + 20_000))
                        L("Test alert in 20 seconds. Lock your phone now.", "تنبيه تجريبي بعد 20 ثانية. اقفل هاتفك الآن.")
                    else L(
                        "Exact alarms are not allowed. Use the button above and enable them.",
                        "المنبهات الدقيقة غير مسموحة. استخدم الزر أعلاه لتفعيلها."
                    )
                }) { Text(L("Test alert in 20 seconds", "تنبيه تجريبي بعد 20 ثانية")) }
            }

            Text(status)

            Text(L("Live train progress", "تقدم القطار مباشرة"), style = MaterialTheme.typography.titleMedium)
            if (live) Text(
                L(
                    "Tap a station on the map when you reach it to confirm where you are.",
                    "اضغط على المحطة في الخريطة عند وصولك لتأكيد موقعك."
                )
            )
            LiveTrainMap(
                active = live,
                legs = shownLegs,
                legIdx = mapLegIdx,
                anchorIdx = anchorIdx,
                anchorT = anchorT,
                defSeg = tDef,
                lang = lang,
                trainIcon = TrainIcon.values()[settings.trainIcon.coerceIn(0, 1)],
                onPick = if (live) ({ legI: Int, idx: Int -> onPickPath(legI, idx) }) else null
            )

            val ls = learnStats
            Text(
                if (ls != null) L(
                    "Learning: about ${"%.1f".format(ls.first)} min per station (${ls.second} checkpoints, stored on this phone)",
                    "التعلّم: حوالي ${"%.1f".format(ls.first)} د لكل محطة (${ls.second} نقطة تأكيد، محفوظة على هذا الهاتف)"
                ) else L("Learning: no confirmed checkpoints yet", "التعلّم: لا توجد نقاط مؤكدة بعد")
            )

            if (showTestTools) {
                Text("Debug launch: $launchText", style = MaterialTheme.typography.bodySmall)
                Text("Debug last crash: $crashText", style = MaterialTheme.typography.bodySmall)
                Text("Debug notification: $diagText", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}