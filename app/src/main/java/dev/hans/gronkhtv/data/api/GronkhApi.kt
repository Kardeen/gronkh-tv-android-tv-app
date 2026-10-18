package dev.hans.gronkhtv.data.api

import dev.hans.gronkhtv.data.model.PagedCategories
import dev.hans.gronkhtv.data.model.PagedVideos
import dev.hans.gronkhtv.data.model.TagListResponse
import dev.hans.gronkhtv.data.model.Video
import dev.hans.gronkhtv.data.model.VideoListResponse
import dev.hans.gronkhtv.data.model.VideoResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

object GronkhApi {

    /**
     * Client fuer die gronkh.tv v3-API (https://backend.gronkh.tv/v3).
     * Keine Authentifizierung noetig. Wichtig: kein Referer-Header senden –
     * der Server blockiert POST mit Referer (HTTP 419). Der Server antwortet
     * gelegentlich mit einer HTML-Fehlerseite statt JSON – daher wird jede
     * Anfrage bis zu dreimal wiederholt.
     */
    private const val BASE = "https://backend.gronkh.tv/v3"
    private const val USER_AGENT = "Mozilla/5.0 (Android TV) GronkhTVApp/1.0"

    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .build()
            )
        }
        .build()

    // ---- roher HTTP-Kern mit Retry ----

    private suspend fun httpGet(url: String): String =
        httpCall(Request.Builder().url(url).get().build())

    private suspend fun httpPostJson(url: String, body: String): String =
        httpCall(
            Request.Builder().url(url)
                .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
        )

    private suspend fun httpCall(request: Request): String = withContext(Dispatchers.IO) {
        var lastError: Exception? = null
        repeat(3) { attempt ->
            try {
                client.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code} bei ${request.url}")
                    if (body.trimStart().startsWith("<")) {
                        // Server-Glitch: HTML-Fehlerseite statt JSON -> Retry
                        throw IOException("Ungueltige Antwort (HTML statt JSON)")
                    }
                    return@withContext body
                }
            } catch (e: IOException) {
                lastError = e
                delay(400L * (attempt + 1))
            }
        }
        throw lastError ?: IOException("Anfrage fehlgeschlagen: ${request.url}")
    }

    // ---- Endpoints ----

    /** Neueste / beliebte / zufaellige Videos (liefert fix 8 Items). */
    suspend fun discovery(kind: DiscoveryKind): List<Video> {
        val body = httpGet("$BASE/videos/discovery/${kind.path}")
        return json.decodeFromString<VideoListResponse>(body).data
    }

    /**
     * Paginierte Volltextsuche; ohne query die Gesamtliste aller Videos.
     * Achtung: "query" darf nur mit nicht-leerem String gesendet werden,
     * null/"" fuehrt zu HTTP 422 -> Feld daher komplett weglassen.
     */
    suspend fun search(query: String?, page: Int, dir: String = "desc"): PagedVideos {
        val q = query?.trim().orEmpty()
        val payload = buildJsonObject {
            put("dir", dir)
            put("sort", "date")
            put("page", page)
            if (q.isNotEmpty()) put("query", q)
        }.toString()
        val body = httpPostJson("$BASE/videos/search", payload)
        return json.decodeFromString<PagedVideos>(body)
    }

    /** Ein Video per Episodennummer. */
    suspend fun videoByEpisode(episode: Int): Video {
        val body = httpGet("$BASE/videos/episode/$episode")
        return json.decodeFromString<VideoResponse>(body).data
            ?: throw IOException("Video zur Episode $episode nicht gefunden")
    }

    /** Ein Video per UUID. */
    suspend fun videoByUuid(uuid: String): Video {
        val body = httpGet("$BASE/videos/$uuid")
        return json.decodeFromString<VideoResponse>(body).data
            ?: throw IOException("Video $uuid nicht gefunden")
    }

    /**
     * Kategorien-Suche; ohne query die Gesamtliste aller Kategorien
     * (paginiert, 20 pro Seite, alphabetisch sortiert).
     * Wie bei der Video-Suche ein leeres query-Feld weglassen.
     */
    suspend fun categorySearch(query: String?, page: Int): PagedCategories {
        val q = query?.trim().orEmpty()
        val payload = buildJsonObject {
            put("page", page)
            if (q.isNotEmpty()) put("query", q)
        }.toString()
        val body = httpPostJson("$BASE/categories/search", payload)
        return json.decodeFromString<PagedCategories>(body)
    }

    /** Videos einer Kategorie (slug z. B. "3726-just-chatting"), paginiert. */
    suspend fun categoryVideos(slug: String, page: Int): PagedVideos {
        val body = httpGet("$BASE/categories/$slug/videos?page=$page")
        return json.decodeFromString<PagedVideos>(body)
    }

    /** Alle Tags. */
    suspend fun tags(): List<dev.hans.gronkhtv.data.model.Tag> {
        val body = httpGet("$BASE/tags")
        return json.decodeFromString<TagListResponse>(body).data
    }

    /**
     * Rohtext-Download (z. B. Sprite-Preview-VTT fuer die Scrub-Vorschau im Player).
     */
    suspend fun fetchText(url: String): String = httpGet(url)
}

enum class DiscoveryKind(val path: String) {
    NEWEST("newest"),
    HOT("hot"),
    RANDOM("random"),
}
