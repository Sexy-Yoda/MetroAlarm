package com.example.metroalarm

fun tr(lang: AppLang, en: String, ar: String): String = if (lang == AppLang.AR) ar else en

fun langOf(ord: Int): AppLang = if (ord == 1) AppLang.AR else AppLang.EN

fun routeText(lang: AppLang, route: Int): String {
    val s = Planner.routeShort(route)
    return if (lang == AppLang.AR) s.replace("Line", "الخط").replace("Branch", "الفرع") else s
}

fun stopsLeft(lang: AppLang, n: Int): String =
    if (lang != AppLang.AR) {
        if (n == 1) "1 stop left" else "$n stops left"
    } else when {
        n == 1 -> "تبقت محطة واحدة"
        n == 2 -> "تبقت محطتان"
        n in 3..10 -> "تبقت $n محطات"
        else -> "تبقت $n محطة"
    }