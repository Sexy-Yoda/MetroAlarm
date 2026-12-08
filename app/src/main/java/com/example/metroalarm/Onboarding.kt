package com.example.metroalarm

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object Onboarding {
    private fun p(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    fun isDone(ctx: Context): Boolean = p(ctx).getBoolean("onboarded", false)
    fun setDone(ctx: Context, v: Boolean = true) {
        p(ctx).edit().putBoolean("onboarded", v).apply()
    }
}

private class IntroPage(
    val emoji: String,
    val title: String,
    val body: String,
    val points: List<String>
)

private fun introPages(lang: AppLang): List<IntroPage> = listOf(
    IntroPage(
        "🚇",
        tr(lang, "Welcome to Metro Alarm", "مرحبًا بك في منبه المترو"),
        tr(
            lang,
            "Rest, read or scroll on the train. Metro Alarm vibrates quietly before your stop so you do not miss it.",
            "ارتح أو اقرأ أو تصفح على القطار. ينبهك منبه المترو باهتزاز هادئ قبل محطتك حتى لا تفوتك."
        ),
        listOf(
            tr(lang, "Works fully offline and needs no account", "يعمل بالكامل دون إنترنت وبدون حساب"),
            tr(lang, "Your data stays on this phone", "بياناتك تبقى على هذا الهاتف"),
            tr(
                lang,
                "Covers Cairo Metro Lines 1, 2 and 3 with English and Arabic names",
                "يغطي الخطوط 1 و2 و3 لمترو القاهرة بأسماء عربية وإنجليزية"
            )
        )
    ),
    IntroPage(
        "📍",
        tr(lang, "Pick your stations", "اختر محطاتك"),
        tr(
            lang,
            "Choose where you start and where you get off. You never pick a line, the app works it out.",
            "اختر محطة البداية ومحطة النزول. لا تحتاج لاختيار الخط، التطبيق يحدده."
        ),
        listOf(
            tr(
                lang,
                "Search by English or Arabic name, or type Line 1, 2 or 3 to browse a whole line",
                "ابحث بالاسم العربي أو الإنجليزي، أو اكتب الخط 1 أو 2 أو 3 لاستعراض خط كامل"
            ),
            tr(
                lang,
                "Interchange stations are marked, and the app plans changes between lines for you",
                "محطات التبديل معلّمة، والتطبيق يخطط التبديل بين الخطوط"
            ),
            tr(
                lang,
                "Start on one line and finish on another, it just works",
                "ابدأ من خط وانتهِ على خط آخر بسهولة"
            )
        )
    ),
    IntroPage(
        "🗺️",
        tr(lang, "Follow your trip on the map", "تابع رحلتك على الخريطة"),
        tr(
            lang,
            "The map shows only the stations you will pass, across every line on your trip.",
            "تعرض الخريطة المحطات التي ستمر بها فقط، عبر كل خطوط رحلتك."
        ),
        listOf(
            tr(lang, "Tap \"I'm on the train\" to start", "اضغط «أنا في القطار» للبدء"),
            tr(
                lang,
                "Tap a station when you reach it to correct your position and the arrival time",
                "اضغط على المحطة عند وصولك لتصحيح موقعك ووقت الوصول"
            ),
            tr(
                lang,
                "The app learns your real travel times over time, stored only on this phone",
                "يتعلم التطبيق أوقات رحلتك الفعلية مع الوقت، ويحفظها على هذا الهاتف فقط"
            ),
            tr(lang, "Choose a train icon style in Settings", "اختر شكل القطار من الإعدادات")
        )
    ),
    IntroPage(
        "⏰",
        tr(lang, "Quiet alerts before your stop", "تنبيهات هادئة قبل محطتك"),
        tr(
            lang,
            "A gentle vibration warns you before each exit and each change.",
            "اهتزاز خفيف ينبهك قبل كل محطة نزول وكل تبديل."
        ),
        listOf(
            tr(
                lang,
                "Choose how many minutes early, 5 by default, in Settings",
                "اختر عدد الدقائق المبكرة (5 افتراضيًا) من الإعدادات"
            ),
            tr(
                lang,
                "Pick gentle, normal or strong vibration and your snooze length",
                "اختر قوة الاهتزاز ومدة الغفوة"
            ),
            tr(
                lang,
                "If your estimated arrival passes, the app warns you that you may have missed your stop. Then choose \"Still on train\" or \"I got off\"",
                "إذا تجاوز وقت الوصول المتوقع، ينبهك التطبيق أنك ربما فاتتك محطتك. ثم اختر «ما زلت في القطار» أو «نزلت»"
            )
        )
    ),
    IntroPage(
        "🕒",
        tr(lang, "Use the platform board", "استخدم لوحة الرصيف"),
        tr(
            lang,
            "Station boards show minutes until the next trains. Type them in and the app turns them into real clock times.",
            "تعرض لوحات المحطات الدقائق المتبقية للقطارات القادمة. اكتبها ليحولها التطبيق إلى أوقات فعلية."
        ),
        listOf(
            tr(
                lang,
                "Type the minutes like 3 7 10 (up to 5 trains). Type 0 if a train is arriving now",
                "اكتب الدقائق مثل 3 7 10 (حتى 5 قطارات). اكتب 0 إذا كان القطار يصل الآن"
            ),
            tr(
                lang,
                "Tap the train you will take, then press Save right away",
                "اضغط على القطار الذي ستركبه ثم احفظ فورًا"
            ),
            tr(
                lang,
                "Board empty? Leave it blank and the app estimates",
                "اللوحة فارغة؟ اتركها فارغة وسيقدّر التطبيق الوقت"
            )
        )
    ),
    IntroPage(
        "🔔",
        tr(lang, "Live trip notification", "إشعار الرحلة المباشر"),
        tr(
            lang,
            "A notification follows your trip while you use other apps or lock your phone.",
            "يتابع إشعار رحلتك أثناء استخدام تطبيقات أخرى أو عند قفل الهاتف."
        ),
        listOf(
            tr(
                lang,
                "On Android 16 and newer it appears as a Live Update with a progress bar and countdown",
                "على أندرويد 16 وما بعده يظهر كتحديث مباشر مع شريط تقدم وعد تنازلي"
            ),
            tr(
                lang,
                "On older Android it is a regular notification with a progress bar",
                "على الإصدارات الأقدم يظهر كإشعار عادي مع شريط تقدم"
            ),
            tr(
                lang,
                "Use \"End trip\" or \"Still on train\" right from the notification",
                "استخدم «إنهاء الرحلة» أو «ما زلت في القطار» من الإشعار مباشرة"
            )
        )
    )
)

@Composable
fun OnboardingScreen(lang: AppLang, onDone: () -> Unit) {
    val pages = remember(lang) { introPages(lang) }
    val total = pages.size + 1
    val pager = rememberPagerState(pageCount = { total })
    val scope = rememberCoroutineScope()
    val page = pager.currentPage

    BackHandler(enabled = page > 0) {
        scope.launch { pager.animateScrollToPage(page - 1) }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth().height(48.dp), horizontalArrangement = Arrangement.End) {
            if (page < total - 1) {
                TextButton(onClick = onDone) { Text(tr(lang, "Skip", "تخطي")) }
            }
        }

        HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth()) { i ->
            if (i < pages.size) IntroPageContent(pages[i]) else SetupPage(lang)
        }

        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (page > 0) {
                TextButton(onClick = { scope.launch { pager.animateScrollToPage(page - 1) } }) {
                    Text(tr(lang, "Back", "رجوع"))
                }
            } else {
                Spacer(Modifier.width(72.dp))
            }

            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                repeat(total) { i ->
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .height(8.dp)
                            .width(if (i == page) 22.dp else 8.dp)
                            .background(
                                if (i == page) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(4.dp)
                            )
                    )
                }
            }

            if (page < total - 1) {
                Button(onClick = { scope.launch { pager.animateScrollToPage(page + 1) } }) {
                    Text(tr(lang, "Next", "التالي"))
                }
            } else {
                Button(onClick = onDone) { Text(tr(lang, "Get started", "ابدأ")) }
            }
        }
    }
}

@Composable
private fun IntroPageContent(p: IntroPage) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        Box(
            Modifier.size(112.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(p.emoji, fontSize = 52.sp)
        }
        Text(p.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(p.body, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                p.points.forEach { Text("•  $it", style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

private fun openNotificationSettings(ctx: Context) {
    val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
    ctx.startActivity(i)
}

@Composable
private fun SetupPage(lang: AppLang) {
    val ctx = LocalContext.current
    var notifOk by remember { mutableStateOf(NotificationManagerCompat.from(ctx).areNotificationsEnabled()) }
    var exactOk by remember {
        mutableStateOf(Build.VERSION.SDK_INT < 31 || AlarmScheduler.canScheduleExact(ctx))
    }
    LaunchedEffect(Unit) {
        while (true) {
            notifOk = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
            exactOk = Build.VERSION.SDK_INT < 31 || AlarmScheduler.canScheduleExact(ctx)
            delay(1000)
        }
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val allowed = tr(lang, "Allowed", "مسموح")

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        Box(
            Modifier.size(112.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text("✅", fontSize = 52.sp)
        }
        Text(
            tr(lang, "Two quick permissions", "إذنان سريعان"),
            style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center
        )
        Text(
            tr(
                lang,
                "These let the alert work reliably. You can change them later in Android settings.",
                "تساعد هذه الأذونات على عمل التنبيه بشكل موثوق. يمكنك تغييرها لاحقًا من إعدادات أندرويد."
            ),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr(lang, "Notifications", "الإشعارات"), style = MaterialTheme.typography.titleSmall)
                Text(
                    tr(
                        lang,
                        "Shows your live trip and warns you if you may have missed your stop.",
                        "يعرض رحلتك مباشرة وينبهك إذا ربما فاتتك محطتك."
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (notifOk) {
                    Text(allowed, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                } else {
                    Button(onClick = {
                        if (Build.VERSION.SDK_INT >= 33) {
                            notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            openNotificationSettings(ctx)
                        }
                    }) { Text(tr(lang, "Allow notifications", "السماح بالإشعارات")) }
                    TextButton(onClick = { openNotificationSettings(ctx) }) {
                        Text(tr(lang, "Open notification settings", "فتح إعدادات الإشعارات"))
                    }
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr(lang, "Exact alarms", "المنبهات الدقيقة"), style = MaterialTheme.typography.titleSmall)
                Text(
                    tr(
                        lang,
                        "Your alert has to go off at a precise moment, for example 5 minutes before your stop. " +
                                "Without this, Android can delay it by several minutes to save battery. " +
                                "The app uses it only to time your alert. Nothing leaves your phone.",
                        "يجب أن يرن التنبيه في لحظة دقيقة، مثلًا قبل محطتك بـ 5 دقائق. " +
                                "بدون هذا الإذن قد يؤخره أندرويد عدة دقائق لتوفير البطارية. " +
                                "يستخدمه التطبيق لضبط وقت التنبيه فقط. لا شيء يغادر هاتفك."
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (exactOk) {
                    Text(allowed, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                } else {
                    Button(onClick = {
                        if (Build.VERSION.SDK_INT >= 31) {
                            ctx.startActivity(
                                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))
                            )
                        }
                    }) { Text(tr(lang, "Allow exact alarms", "السماح بالمنبهات الدقيقة")) }
                }
            }
        }
    }
}