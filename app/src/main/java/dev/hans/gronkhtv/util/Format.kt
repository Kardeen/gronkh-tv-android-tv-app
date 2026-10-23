package dev.hans.gronkhtv.util

import java.text.NumberFormat
import java.util.Locale

/** 35706 -> "9:55:06", 754 -> "12:34" */
fun formatDuration(seconds: Long): String {
    if (seconds <= 0) return "0:00"
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** "2026-06-12T16:08:54.000000Z" -> "12.06.2026" (ohne java.time, minSdk-23-kompatibel) */
fun formatDate(iso: String): String {
    if (iso.length < 10) return ""
    val parts = iso.take(10).split("-")
    if (parts.size != 3) return ""
    return "${parts[2]}.${parts[1]}.${parts[0]}"
}

fun formatViews(views: Int): String =
    NumberFormat.getIntegerInstance(Locale.GERMANY).format(views.toLong())

/**
 * Nutzernamen fuer schmale Plaetze (Konto-Button in der Home-Leiste) auf
 * 10 Zeichen kuerzen und mit "..." markieren, damit lange Namen die
 * Leiste nicht umbrechen oder sprengen.
 */
fun shortName(name: String): String =
    if (name.length > 10) name.take(10) + "..." else name

/**
 * Aeltere Videos (bis Episode 1102) haben 640x360-Thumbnails; am CDN
 * existiert dann eine 1280x720-Variante mit "_720" vor der Endung.
 */
fun bigThumbnailUrl(thumbnail: String): String {
    if (!thumbnail.endsWith(".jpg") || thumbnail.contains("_720")) return thumbnail
    return thumbnail.removeSuffix(".jpg") + "_720.jpg"
}
