package com.example.metroalarm

data class MetroLine(val name: String, val stations: List<String>)
data class RouteMap(val main: List<String>, val branch: List<String>, val splitIdx: Int)

object Metro {
    val line3Shared = listOf(
        "Adly Mansour",
        "El Haykestep",
        "Omar Ibn El Khattab",
        "Qobaa",
        "Hesham Barakat",
        "El Nozha",
        "Nadi El Shams",
        "Alf Maskan",
        "Heliopolis",
        "Haroun",
        "Al-Ahram",
        "Koleyet El-Banat",
        "Stadium",
        "Fair Zone",
        "Abbassia",
        "Abdou Pasha",
        "El Geish",
        "Bab El Shaaria",
        "Ataba",
        "Nasser",
        "Maspero",
        "Safaa Hegazy",
        "Kit Kat"
    )

    val lines = listOf(
        MetroLine("Line 1 (New El Marg - Helwan)", listOf(
            "New El Marg",
            "El Marg",
            "Ezbet El Nakhl",
            "Ain Shams",
            "El Matareya",
            "Helmiet El Zeitoun",
            "Hadayeq El Zeitoun",
            "Saray El Qobba",
            "Hammamat El Qobba",
            "Kobri El Qobba",
            "Manshiet El Sadr",
            "El Demerdash",
            "Ghamra",
            "Al Shohadaa",
            "Orabi",
            "Nasser",
            "Sadat",
            "Saad Zaghloul",
            "Sayeda Zeinab",
            "El Malek El Saleh",
            "Mar Girgis",
            "El Zahraa",
            "Dar El Salam",
            "Hadayek El Maadi",
            "Maadi",
            "Sakanat El Maadi",
            "Tora El Balad",
            "Kozzika",
            "Tora El Asmant",
            "El Maasara",
            "Hadayek Helwan",
            "Wadi Hof",
            "Helwan University",
            "Ain Helwan",
            "Helwan"
        )),
        MetroLine("Line 2 (Shubra El Kheima - El Mounib)", listOf(
            "Shubra El Kheima",
            "Faculty of Agriculture",
            "El Mazallat",
            "Khalafawy",
            "Saint Teresa",
            "Rod El Farag",
            "Massara",
            "Al Shohadaa",
            "Ataba",
            "Mohamed Naguib",
            "Sadat",
            "Opera",
            "Dokki",
            "El Bohouth",
            "Cairo University",
            "Faisal",
            "Giza",
            "Omm El Masryeen",
            "Sakiat Mekki",
            "El Mounib"
        )),
        MetroLine("Line 3 - Branch A (Adly Mansour - Rod El Farag Corridor)",
            line3Shared + listOf(
                "Sudan",
                "Imbaba",
                "El Bohy",
                "El Qawmeya El Arabia",
                "Ring Road",
                "Rod El Farag Corridor"
            )),
        MetroLine("Line 3 - Branch B (Adly Mansour - Cairo University)",
            line3Shared + listOf(
                "Tawfikia",
                "Wadi El Nile",
                "Gamat El Dowal",
                "Boulak El Dakrour",
                "Cairo University"
            ))
    )

    val lineNumbers = listOf(1, 2, 3, 3)

    val interchanges = mapOf(
        "Al Shohadaa" to listOf(1, 2),
        "Sadat" to listOf(1, 2),
        "Nasser" to listOf(1, 3),
        "Ataba" to listOf(2, 3),
        "Cairo University" to listOf(2, 3)
    )

    fun routeMap(routeIdx: Int): RouteMap =
        if (routeIdx < 2) RouteMap(lines[routeIdx].stations, emptyList(), -1)
        else {
            val split = line3Shared.size - 1
            RouteMap(lines[2].stations, lines[3].stations.drop(split + 1), split)
        }
}