package dev.hans.gronkhtv.data.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Ein Release-Asset aus der GitHub-API. `digest` liefert GitHub seit 2024 als
 * `sha256:<hex>` — fehlt es (aeltere Releases), wird die Signaturpruefung
 * trotzdem durchgefuehrt, nur der Hash-Vergleich entfaellt.
 */
@Serializable
data class GhAsset(
    val name: String,
    val size: Long,
    @SerialName("browser_download_url") val browserDownloadUrl: String,
    val digest: String? = null,
)

/** Ein verfuegbares Update in der Form, die Controller und Overlay brauchen. */
data class AvailableUpdate(
    val tag: String,
    val version: String,
    val changelog: String,
    val apkUrl: String,
    val apkSize: Long,
    val sha256: String?,
    val releaseUrl: String,
)

/**
 * Reine Release-Logik ohne Android-Abhaengigkeiten, damit sie sich als
 * JUnit-Test pruefen laesst. Die Netzabfrage kommt in Task 2 dazu.
 */
object UpdateApi {

    /** Parst ein Semver-Tripel; `null`, wenn der Tag nicht numerisch ist. */
    fun parseVersion(version: String): List<Int>? {
        // Suffixe (-beta1) und fuehrendes v werden ignoriert; das Update-Urteil
        // haengt nur an den Zahlen.
        val base = version.trim().removePrefix("v").substringBefore('-')
        if (base.isEmpty()) return null
        val parts = base.split('.')
        if (parts.size > 3) return null
        return parts.map { it.toIntOrNull() ?: return null }
    }

    /** Strikter Vergleich: nur eine echte hoehere Version ist ein Update. */
    fun isNewer(remoteTag: String, installedVersion: String): Boolean {
        val remote = parseVersion(remoteTag) ?: return false
        val local = parseVersion(installedVersion) ?: return false
        val size = maxOf(remote.size, local.size)
        for (i in 0 until size) {
            val r = remote.getOrElse(i) { 0 }
            val l = local.getOrElse(i) { 0 }
            if (r != l) return r > l
        }
        return false
    }

    /**
     * Kuerzt die GitHub-Release-Notizen auf das, was im Overlay lesbar ist:
     * ohne "Full Changelog"-Zeile, ohne Markdown-Header, Bullets als "•".
     * Wird gekuerzt, endet der Text mit "…".
     */
    fun trimChangelog(body: String, maxLines: Int = 12, maxChars: Int = 900): String {
        val cleaned = body.lines()
            .filterNot { it.contains("Full Changelog", ignoreCase = true) }
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { line ->
                when {
                    line.startsWith("* ") -> "• " + line.removePrefix("* ").trim()
                    line.startsWith("- ") -> "• " + line.removePrefix("- ").trim()
                    else -> line
                }
            }
            .map { it.replace("**", "").replace("`", "").replace("*", "").replace("_", "") }
            .filter { it.isNotEmpty() }

        var truncated = false
        var lines = cleaned
        if (lines.size > maxLines) {
            lines = lines.take(maxLines)
            truncated = true
        }
        var text = lines.joinToString("\n")
        if (text.length > maxChars) {
            text = text.take(maxChars).trimEnd()
            truncated = true
        }
        if (truncated && !text.endsWith("…")) text += "…"
        return text
    }

    /** Normalisiert GitHubs `sha256:<hex>`; `null` bei fehlendem/unbekanntem Format. */
    fun parseDigest(digest: String?): String? {
        val value = digest?.trim().orEmpty()
        if (!value.startsWith("sha256:", ignoreCase = true)) return null
        return value.substring("sha256:".length).trim().lowercase().ifEmpty { null }
    }

    /** Waehlt das erste APK-Asset; Releases ohne APK werden ignoriert. */
    fun pickApk(assets: List<GhAsset>): GhAsset? =
        assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
}
