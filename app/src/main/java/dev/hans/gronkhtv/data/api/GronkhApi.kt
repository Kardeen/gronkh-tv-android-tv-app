package dev.hans.gronkhtv.data.api

import dev.hans.gronkhtv.data.AuthStore
import dev.hans.gronkhtv.data.CanPeekCookies
import dev.hans.gronkhtv.data.model.Channel
import dev.hans.gronkhtv.data.model.PagedCategories
import dev.hans.gronkhtv.data.model.PagedCategoriesWire
import dev.hans.gronkhtv.data.model.PagedVideos
import dev.hans.gronkhtv.data.model.PagedWatched
import dev.hans.gronkhtv.data.model.TagListResponse
import dev.hans.gronkhtv.data.model.Video
import dev.hans.gronkhtv.data.model.VideoListResponse
import dev.hans.gronkhtv.data.model.VideoResponse
import dev.hans.gronkhtv.data.model.toCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLDecoder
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
        .cookieJar(DeferredCookieJar { attachedCookieJar })
        .build()

    // ---- Cookie-Anmeldung (Sanctum SPA-Cookie-Auth) ----

    /**
     * Delegierter CookieJar: bis zur Anmeldung leer, danach reicht er an den
     * angesetellten persistenzen Jar des AuthStore durch (per attachCookieJar).
     */
    @Volatile
    private var attachedCookieJar: CookieJar? = null

    /** Nachtraegliches Einhaengen des persistenten Jars (passiert am App-Start). */
    fun attachCookieJar(jar: CookieJar) {
        attachedCookieJar = jar
    }

    private class DeferredCookieJar(private val provider: () -> CookieJar?) : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<okhttp3.Cookie>) {
            provider()?.saveFromResponse(url, cookies)
        }

        override fun loadForRequest(url: HttpUrl): List<okhttp3.Cookie> =
            provider()?.loadForRequest(url) ?: emptyList()
    }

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

    // ---- roher Auth-Kern (ohne Retry, ohne JSON-Validierung) ----

    /**
     * Auth-Endpunkte brauchen den HTTP-Status unverpackt (202 = 2FA noetig,
     * 419 = CSRF-Mismatch, 429 = Rate-Limit) – deshalb hier kein Retry und
     * keine HTML/JSON-Heuristik. Der Call darf NICHT wie die Daten-Endpunkte
     * wiederholt werden: 429 bedeutet Fuehn-Sekunden-Cooldown, und ein
     * Wiederholungslauf der falschen Zugangsdaten wuerde das Rate-Limit
     * sofort wieder triggern.
     */
    private suspend fun authRaw(request: Request): Pair<Int, String> = withContext(Dispatchers.IO) {
        client.newCall(request).execute().use { response ->
            Pair(response.code, response.body?.string().orEmpty())
        }
    }

    /**
     * Sanctum-Tanz: CSRF-Cookies holen; der danach gesetzte XSRF-TOKEN-Cookie
     * ist URL-kodiert, im Header muss er dekodiert eingehen (macht der Browser
     * genauso). Wichtig: Origin wird auf den Auth-Endpunkten benoetigt
     * (Sanctum stateful-Pruefung), Referer weiterhin NICHT senden - der
     * Server blockiert Referer-POSTs (siehe httpCall-Doku).
     */
    private suspend fun fetchCsrfCookie(): Int {
        val (code, _) = authRaw(Request.Builder().url("$BASE/csrf-cookie").get().build())
        return code
    }

    private fun xsrfHeaderValue(): String? {
        val raw = (attachedCookieJar as? CanPeekCookies)?.peek(AuthStore.COOKIE_XSRF)
            ?: return null
        return runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrNull() ?: raw
    }

    // ---- Endpoints ----

    /** Neueste / beliebte / zufaellige Videos (liefert fix 8 Items). */
    suspend fun discovery(kind: DiscoveryKind): List<Video> {
        val body = httpGet("$BASE/videos/discovery/${kind.path}")
        return json.decodeFromString<VideoListResponse>(body).data
    }

    /**
     * Paginierte Volltextsuche; ohne query die Gesamtliste aller Videos.
     * Feldnamen aus dem aktuellen Web-Bundle: "order" + "dir" - das fruehere
     * "sort" ignoriert der Server inzwischen (Ergebnis kam dann in
     * Episode-Reihenfolge statt nach Datum). Gueltige order-Werte, sonst
     * HTTP 422 "The selected order is invalid.": relevancy, title, episode,
     * views, duration, uploaded ("uploaded" = Datum/created_at; die alten
     * Werte created_at, meta_length und season lehnt der Server jetzt ab).
     * Achtung: "query" darf nur mit nicht-leerem String gesendet werden,
     * null/"" fuehrt zu HTTP 422 -> Feld daher komplett weglassen.
     */
    suspend fun search(
        query: String?,
        page: Int,
        dir: String = "desc",
        order: String = "uploaded",
    ): PagedVideos {
        val q = query?.trim().orEmpty()
        val payload = buildJsonObject {
            put("order", order)
            put("dir", dir)
            put("page", page)
            if (q.isNotEmpty()) put("query", q)
        }.toString()
        val body = httpPostJson("$BASE/videos/search", payload)
        return json.decodeFromString<PagedVideos>(body)
    }

    /**
     * Videothek-Abfrage (wie der /streams-Filter der Web-App): POST
     * /videos/search mit Sortierung, Zeitraum und Tag-Filter. Feldnamen
     * exakt aus dem Web-Bundle uebernommen:
     *  - "order"  (relevancy | title | episode | views | duration | uploaded)
     *  - "dir"    (desc | asc)
     *  - "after"/"before" nur PAARWEISE senden: alleiniges nach/before
     *    gibt HTTP 422 (Web-Verhalten identisch - beide isValid verausg.)
     *  - "tags"   als Liste von Tag-ID-STRINGS ("6", nicht 6)
     *  - "exclude_partially_watched"/"exclude_fully_watched": nur bei true
     *    senden. Der Server wertet sie aus (App-Test mit App-Cookie:
     *    782 -> 678 Videos bei "Teilweise geschaut", 782 -> 765 bei
     *    "Komplett geschaut"); ganz ohne Session-Cookie bleiben sie
     *    wirkungslos, schaden aber nicht.
     * "uploaded" ist die Datums-Sortierung; frueher gespeicherte Werte
     * (created_at, meta_length, season) werden auf die aktuellen
     * Server-Werte abgebildet, weil der Server sie sonst mit 422 ablehnt.
     * Ein leeres query-Feld wird - wie ueberall - komplett weggelassen.
     */
    suspend fun videothekSearch(
        page: Int,
        order: String = "uploaded",
        dir: String = "desc",
        afterIso: String? = null,
        beforeIso: String? = null,
        tagIds: List<Int> = emptyList(),
        excludePartially: Boolean = false,
        excludeFully: Boolean = false,
    ): PagedVideos {
        val serverOrder = when (order) {
            "created_at" -> "uploaded"
            "meta_length" -> "duration"
            "season" -> "episode"
            else -> order
        }
        val payload = buildJsonObject {
            put("page", page)
            put("order", serverOrder)
            put("dir", dir)
            val range = !afterIso.isNullOrEmpty() && !beforeIso.isNullOrEmpty()
            if (range) {
                put("after", afterIso)
                put("before", beforeIso)
            }
            if (excludePartially) put("exclude_partially_watched", true)
            if (excludeFully) put("exclude_fully_watched", true)
            if (tagIds.isNotEmpty()) {
                put("tags", JsonArray(tagIds.map { JsonPrimitive(it.toString()) }))
            }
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
     * Die Antwort kommt verschachtelt (slug/Zaehler unter "meta",
     * Cover unter "urls.cover" bzw. "game.cover.url") und wird hier
     * auf das flache Category-Modell abgebildet.
     */
    suspend fun categorySearch(query: String?, page: Int): PagedCategories {
        val q = query?.trim().orEmpty()
        val payload = buildJsonObject {
            put("page", page)
            if (q.isNotEmpty()) put("query", q)
        }.toString()
        val body = httpPostJson("$BASE/categories/search", payload)
        val wire = json.decodeFromString<PagedCategoriesWire>(body)
        return PagedCategories(
            data = wire.data.map { it.toCategory() },
            meta = wire.meta,
        )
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

    // ---- Anmeldung ----

    /**
     * E-Mail/Passwort-Login. Ablauf:
     *  1. GET /csrf-cookie  (204, setzt XSRF-TOKEN + copycat-session)
     *  2. POST /auth {login, password, "2fa_code"?} mit X-XSRF-TOKEN + Origin
     *     - 204  -> angemeldet; danach /users/self zum Account-Nachladen
     *     - 202  -> Zwei-Faktor-Code noetig (zweiter Aufruf mit Code)
     *     - 429  -> Rate-Limit; Server-Cooldown ist 5 Sekunden
     *     - 419  -> CSRF-Mismatch; EIN Wiederholversuch mit frischen Cookies
     *  Origin ist Pflicht auf den Auth-Endpunkten, Referer verboten.
     */
    suspend fun login(loginName: String, password: String, twoFactorCode: String? = null): LoginResult {
        val payload = buildJsonObject {
            put("login", loginName)
            put("password", password)
            if (!twoFactorCode.isNullOrBlank()) put("2fa_code", twoFactorCode.trim())
        }.toString()

        repeat(2) { attempt ->
            val csrfCode = runCatching { fetchCsrfCookie() }.getOrDefault(-1)
            if (csrfCode != 204) {
                if (attempt == 0) return@repeat
                return LoginResult.Rejected(csrfCode)
            }
            val xsrf = xsrfHeaderValue() ?: return LoginResult.Rejected(0)
            val post = Request.Builder().url("$BASE/auth")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("X-XSRF-TOKEN", xsrf)
                .header("Origin", "https://gronkh.tv")
                .build()
            val step = runCatching { authRaw(post) }.getOrNull()
            if (step == null) {
                if (attempt == 0) return@repeat
                return LoginResult.Error("Login-Anfrage fehlgeschlagen (Netzwerk)")
            }
            val (code, _) = step
            if (code == 419 && attempt == 0) return@repeat // CSRF-Kapriole: frischer Versuch
            return when (code) {
                204 -> {
                    val probe = selfProbe()
                    if (probe.code == 200 && probe.user != null) LoginResult.Success(probe.user)
                    else LoginResult.Rejected(probe.code)
                }
                202 -> LoginResult.NeedCode
                else -> LoginResult.Rejected(code)
            }
        }
        return LoginResult.Error("Login fehlgeschlagen (Unerreichbares Ende)")
    }

    /**
     * Angemeldeten Account nachladen; null, wenn nicht angemeldet oder das
     * Backend streikt. Tolerantes Parsen: {"data": {...}} oder {...}.
     */
    suspend fun selfProbe(): SelfProbe {
        val step = runCatching {
            authRaw(Request.Builder().url("$BASE/users/self").get().build())
        }.getOrNull() ?: return SelfProbe(-1, null)
        val (code, body) = step
        if (code != 200) return SelfProbe(code, null)
        val user = runCatching {
            val root = json.parseToJsonElement(body).jsonObject
            val node = (root["data"] as? JsonObject) ?: root
            json.decodeFromJsonElement<Channel>(node)
        }.getOrNull()
        return SelfProbe(code, user)
    }

    /**
     * Abmeldung: POST /auth/logout (braucht ebenfalls CSRF+Origin); danach
     * leert der Aufrufer lokal CookieJar/Account.
     */
    suspend fun logout(): Boolean {
        val csrfCode = runCatching { fetchCsrfCookie() }.getOrDefault(-1)
        if (csrfCode != 204) return false
        val xsrf = xsrfHeaderValue() ?: return false
        val post = Request.Builder().url("$BASE/auth/logout")
            .post("".toRequestBody())
            .header("X-XSRF-TOKEN", xsrf)
            .header("Origin", "https://gronkh.tv")
            .build()
        val result = runCatching { authRaw(post) }.getOrNull() ?: return false
        val (code, _) = result
        return code == 200 || code == 204
    }

    // ---- Watch-Sync (nur angemeldet) ----

    /**
     * Persoenliche Watch-History (Seite N) nachladen; nur mit gueltiger
     * Copycat-Session (sonst 401). GET /v3/watched/history?page=N, Envelope
     * {"data":[{video, offset_start, offset_end, created_at, id, ...}],
     * "meta":{}}; Offsets in Sekunden, nur Eintraege mit offset_end > 30 s
     * erscheinen (Server-Regel), Standard-Pagination im meta-Objekt.
     */
    suspend fun watchedHistory(page: Int): PagedWatched {
        val body = httpGet("$BASE/watched/history?page=$page")
        return json.decodeFromString<PagedWatched>(body)
    }

    /**
     * Watch-Progress an das Backend melden (nur angemeldet sinnvoll):
     * POST /v3/watched/progress/{video-uuid} mit {"offset": <Sekunden>} -
     * exakt die Formel der Web-SPA (Chunk BJiR-7np: update(videoId, {offset})).
      * Die Antwort besteht aus {"data":{offset, percentage, marked_as_watched, ...}};
      * der Server verhaelt sich so:
      *  - ab offset > 30 s erscheint das Video in /watched/history,
      *  - offset >= duration setzt marked_as_watched = true (komplett geschaut).
      * Gesendet (wie bei /auth) wird der URL-dekodierte X-XSRF-TOKEN im
     * Header; Origin und Referer NICHT senden (per Probe ohne beide getestet,
     * HTTP 200). Bei 419 gibt es EINEN Wiederholversuch mit frisch gezogenem
     * CSRF-Cookie (analog login()); die Antwort parsen wir bewusst nicht,
     * entscheidend bleibt der HTTP-Status.
     */
    suspend fun sendWatched(uuid: String, seconds: Long): Boolean {
        val payload = buildJsonObject {
            put("offset", seconds)
        }.toString()
        repeat(2) { attempt ->
            // Ab dem 2. Versuch (bzw. wenn kein Cookie im Jar liegt) frische
            // CSRF-Cookies ziehen; sonst reicht das gespeicherte XSRF-TOKEN.
            val staleXsrf = xsrfHeaderValue()
            if (attempt > 0 || staleXsrf == null) {
                runCatching { fetchCsrfCookie() }.getOrDefault(-1)
            }
            val xsrf = xsrfHeaderValue() ?: return false
            val post = Request.Builder().url("$BASE/watched/progress/$uuid")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("X-XSRF-TOKEN", xsrf)
                .build()
            val step = runCatching { authRaw(post) }.getOrNull() ?: return false
            when (step.first) {
                in 200..299 -> return true
                419 -> if (attempt > 0) return false // 2. Versuch: endgueltig abbrechen
                else -> return false
            }
        }
        return false
    }
}

sealed interface LoginResult {
    /** Angemeldet; enthaelt den nachgeladenen Account. */
    data class Success(val user: Channel) : LoginResult

    /** HTTP 202: Zwei-Faktor-Code erforderlich (zweiter login()-Aufruf mit Code). */
    object NeedCode : LoginResult

    /** Abgelehnt: 429 Rate-Limit (5 s Cooldown), 419 CSRF, 400/401 Zugangsdaten. */
    data class Rejected(val code: Int) : LoginResult

    /** Netz-/Protokollfehler (keine Status-Antwort vom Backend). */
    data class Error(val message: String) : LoginResult
}

/** Ergebnis von /users/self inklusive HTTP-Code (200 = angemeldet). */
data class SelfProbe(val code: Int, val user: Channel? = null)

enum class DiscoveryKind(val path: String) {
    NEWEST("newest"),
    HOT("hot"),
    RANDOM("random"),
}
