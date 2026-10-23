package dev.hans.gronkhtv.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.hans.gronkhtv.data.api.GronkhApi
import dev.hans.gronkhtv.data.model.Channel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.encodeToString
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

private val Context.authDataStore by preferencesDataStore(name = "auth_state")

/**
 * Anmeldungsfuehrender Zustand der App (Sanctum SPA-Cookie-Auth von gronkh.tv).
 *
 * Wichtig zum Verstaendnis:
 *  - Es gibt KEIN Bearer-Token. Die Backend-Session liegt allein in den
 *    Cookies (XSRF-TOKEN + copycat-session). Der Login ist GET /v3/csrf-cookie
 *    gefolgt von POST /v3/auth {login, password, "2fa_code"?} und danach ein
 *    GET /v3/users/self zum Nachladen des Accounts.
 *  - Cookies muessen App-Neustarts ueberleben, sonst waere man nach jedem
 *    Aufruf wieder ausgeloggt; sie werden serialisiert im DataStore gehalten.
 *  - Beim App-Start wird die Session ueber /users/self geprueft: antwortet
 *    das Backend nicht mit 200, sind Cookies ungueltig und werden verworfen.
 */
class AuthStore(private val context: Context) {

    @Serializable
    data class Account(
        val id: String = "",
        val login: String = "",
        val displayname: String = "",
        val avatarUrl: String? = null,
    ) {
        companion object {
            fun fromChannel(c: Channel): Account = Account(
                id = c.id,
                login = c.login,
                displayname = c.displayname.ifEmpty { c.login },
                avatarUrl = c.urls.avatar,
            )
        }
    }

    /** UI-/App-Zustand: null = ausgeloggt; sonst der angemeldete Account. */
    var account: Account? by mutableStateOf<Account?>(null)
        private set

    private val cookiesKey = stringPreferencesKey("auth_cookies")
    private val accountKey = stringPreferencesKey("auth_account")
    private val cookieListSerializer = ListSerializer(String.serializer())

    private val scope = CoroutineScope(Dispatchers.IO)
    private val cookieWriteMutex = Mutex()

    /** Name -> Cookie (im Cache, damit loadForRequest ohne DataStore-Lesezugriff laeuft). */
    private val cookieCache = LinkedHashMap<String, Cookie>()

    suspend fun initialize() {
        runCatching {
            context.authDataStore.data
                .catch { emit(emptyPreferences()) }
                .first()
        }.onSuccess { prefs ->
            val raw = prefs[cookiesKey]
            if (raw != null) {
                runCatching { GronkhApi.json.decodeFromString(cookieListSerializer, raw) }
                    .getOrNull()
                    ?.mapNotNull { line -> parseCookie(line) }
                    ?.forEach { cookieCache[it.name] = it }
            }
            val rawAcc = prefs[accountKey]
            if (rawAcc != null) {
                runCatching { GronkhApi.json.decodeFromString(Account.serializer(), rawAcc) }
                    .getOrNull()
                    ?.let { account = it }
            }
        }
    }

    private fun parseCookie(line: String): Cookie? = runCatching {
        Cookie.parse(
            HttpUrl.Builder().scheme("https").host(HOST).build(),
            line,
        )
    }.getOrNull()

    /**
     * Persistenter CookieJar: speichert Backend-Cookies im DataStore und
     * liefert sie fuer backend.gronkh.tv-Requests zurueck.
     */
    val cookieJar: CookieJar = object : CookieJar, CanPeekCookies {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            if (cookies.isEmpty()) return
            synchronized(this@AuthStore) {
                cookies.forEach { cookieCache[it.name] = it }
            }
            scope.launch {
                cookieWriteMutex.withLock {
                    val latest = synchronized(this@AuthStore) {
                        GronkhApi.json.encodeToString(
                            cookieListSerializer,
                            cookieCache.values.map { it.toString() },
                        )
                    }
                    runCatching {
                        context.authDataStore.edit { prefs -> prefs[cookiesKey] = latest }
                    }
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> = synchronized(this@AuthStore) {
            cookieCache.values.filter { it.matches(url) }
        }

        override fun peek(name: String): String? = synchronized(this@AuthStore) {
            cookieCache[name]?.value
        }
    }

    suspend fun setAccount(acc: Account?) {
        account = acc
        runCatching {
            context.authDataStore.edit { prefs ->
                if (acc == null) prefs.remove(accountKey)
                else prefs[accountKey] = GronkhApi.json.encodeToString(acc)
            }
        }
    }

    /**
     * Session beim App-Start pruefen: '/users/self' mit den gespeicherten
     * Cookies; 200 -> angemeldet (Account aktualisieren). Nur eindeutige
     * "nicht angemeldet"-Antworten (204/401/419) loeschen die geschspeicherten
     * Cookies; alles andere (5xx/HTML-Glitches/Offline) laesst den Zustand
     * unangetastet, damit ein Server-Flaehler nicht zum Ausloggen fuehrt.
     */
    suspend fun refreshSession() {
        runCatching {
            val probe = GronkhApi.selfProbe()
            when {
                probe.code == 200 && probe.user != null -> setAccount(Account.fromChannel(probe.user))
                probe.code == 204 || probe.code == 401 || probe.code == 419 -> {
                    account = null
                    synchronized(this@AuthStore) { cookieCache.clear() }
                    cookieWriteMutex.withLock {
                        context.authDataStore.edit { prefs ->
                            prefs.remove(accountKey)
                            prefs.remove(cookiesKey)
                        }
                    }
                }
            }
        }
    }

    /** Alles entfernen (Logout). */
    fun clearAuth() {
        account = null
        scope.launch {
            cookieWriteMutex.withLock {
                runCatching {
                    context.authDataStore.edit { prefs ->
                        prefs.remove(accountKey)
                        prefs.remove(cookiesKey)
                    }
                }
            }
        }
        synchronized(this@AuthStore) { cookieCache.clear() }
    }

    companion object {
        const val HOST = "backend.gronkh.tv"

        /** Cookie-Namen, wie sie das Backend setzt (fuer Diagnose/Logs). */
        const val COOKIE_XSRF = "XSRF-TOKEN"
        const val COOKIE_SESSION = "copycat-session"
    }
}

/** Ermittelt cookie-Werte aus dem Jar (fuer den X-XSRF-TOKEN-Header). */
interface CanPeekCookies {
    fun peek(name: String): String?
}
