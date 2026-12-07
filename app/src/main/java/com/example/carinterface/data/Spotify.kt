package com.example.carinterface.data

import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

/** Uma música ou playlist da conta do Spotify. */
data class SpotifyItem(
    val uri: String,
    val title: String,
    val subtitle: String,
    val imageUrl: String?,
    val isPlaylist: Boolean = false,
)

/** Resultado de um pedido de "tocar" pela API: deu certo, precisa de Premium, ou não há aparelho ativo. */
enum class PlayResult { Ok, NeedsPremium, NoDevice, Failed }

/**
 * Conta do Spotify via Web API, com login PKCE (só o Client ID; nenhum segredo fica no app).
 * Os tokens ficam no SettingsStore, cifrados.
 */
class SpotifyClient(private val store: SettingsStore) {

    companion object {
        const val REDIRECT = "carinterface://callback"
        private const val SCOPES = "user-read-recently-played user-top-read user-library-read " +
            "playlist-read-private user-read-playback-state user-modify-playback-state"
    }

    val clientId: String get() = store.getString("spotify_client")
    val connected: Boolean get() = store.getString("sp_refresh").isNotBlank()

    /** Monta o endereço de login e guarda o "verifier" para trocar o código depois. */
    fun authorizeUrl(): String {
        val bytes = ByteArray(48).also { SecureRandom().nextBytes(it) }
        val verifier = b64url(bytes)
        val challenge = b64url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        store.putString("sp_verifier", verifier)
        return "https://accounts.spotify.com/authorize?client_id=${enc(clientId)}&response_type=code" +
            "&redirect_uri=${enc(REDIRECT)}&code_challenge_method=S256&code_challenge=$challenge&scope=${enc(SCOPES)}"
    }

    /** Troca o código que voltou do login pelos tokens. */
    fun finishLogin(code: String) {
        val j = post(
            "https://accounts.spotify.com/api/token",
            mapOf(
                "grant_type" to "authorization_code",
                "code" to code,
                "redirect_uri" to REDIRECT,
                "client_id" to clientId,
                "code_verifier" to store.getString("sp_verifier"),
            ),
        )
        saveTokens(j)
        store.putString("sp_verifier", "")
    }

    fun logout() {
        store.putAll(mapOf("sp_refresh" to "", "sp_access" to "", "sp_exp" to ""))
    }

    private fun saveTokens(j: JSONObject) {
        val values = mutableMapOf(
            "sp_access" to j.getString("access_token"),
            "sp_exp" to (System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000 - 60_000).toString(),
        )
        j.optString("refresh_token").takeIf { it.isNotBlank() }?.let { values["sp_refresh"] = it }
        store.putAll(values)
    }

    private fun token(): String {
        val exp = store.getString("sp_exp").toLongOrNull() ?: 0
        if (System.currentTimeMillis() < exp) store.getString("sp_access").takeIf { it.isNotBlank() }?.let { return it }
        val refresh = store.getString("sp_refresh").ifBlank { error("Spotify não conectado") }
        saveTokens(post("https://accounts.spotify.com/api/token", mapOf(
            "grant_type" to "refresh_token", "refresh_token" to refresh, "client_id" to clientId,
        )))
        return store.getString("sp_access")
    }

    /* ---------------- biblioteca ---------------- */

    fun recentlyPlayed(): List<SpotifyItem> {
        val items = get("/v1/me/player/recently-played?limit=50").getJSONArray("items")
        val seen = LinkedHashMap<String, SpotifyItem>()
        for (i in 0 until items.length()) {
            val t = items.getJSONObject(i).getJSONObject("track")
            track(t)?.let { seen.putIfAbsent(it.uri, it) }
        }
        return seen.values.toList()
    }

    fun topTracks(): List<SpotifyItem> = tracks(get("/v1/me/top/tracks?limit=30&time_range=short_term").getJSONArray("items")) { it }

    fun liked(): List<SpotifyItem> = tracks(get("/v1/me/tracks?limit=40").getJSONArray("items")) { it.getJSONObject("track") }

    fun playlists(): List<SpotifyItem> {
        val items = get("/v1/me/playlists?limit=40").getJSONArray("items")
        return (0 until items.length()).mapNotNull { i ->
            val p = items.optJSONObject(i) ?: return@mapNotNull null
            SpotifyItem(
                uri = p.getString("uri"),
                title = p.optString("name"),
                subtitle = p.optJSONObject("owner")?.optString("display_name").orEmpty(),
                imageUrl = p.optJSONArray("images")?.optJSONObject(0)?.optString("url"),
                isPlaylist = true,
            )
        }
    }

    private fun tracks(arr: org.json.JSONArray, pick: (JSONObject) -> JSONObject): List<SpotifyItem> =
        (0 until arr.length()).mapNotNull { i -> runCatching { track(pick(arr.getJSONObject(i))) }.getOrNull() }

    private fun track(t: JSONObject): SpotifyItem? {
        val uri = t.optString("uri").takeIf { it.startsWith("spotify:track:") } ?: return null
        val artists = t.optJSONArray("artists")
        val artist = (0 until (artists?.length() ?: 0)).joinToString(", ") { artists!!.getJSONObject(it).optString("name") }
        val images = t.optJSONObject("album")?.optJSONArray("images")
        // a menor imagem que ainda fica nítida na lista
        val img = images?.let { it.optJSONObject((it.length() - 2).coerceAtLeast(0))?.optString("url") }
        return SpotifyItem(uri, t.optString("name"), artist, img)
    }

    /** Acha a faixa mais provável para o que foi falado ("Djavan oceano") e devolve o uri dela. */
    fun searchTrack(query: String): String? = runCatching {
        val q = java.net.URLEncoder.encode(query, "UTF-8")
        val items = get("/v1/search?q=$q&type=track&limit=1&market=from_token").getJSONObject("tracks").getJSONArray("items")
        if (items.length() == 0) null else items.getJSONObject(0).optString("uri").takeIf { it.startsWith("spotify:track:") }
    }.getOrNull()

    /**
     * Toca pela API, sem abrir o Spotify. Só funciona com Spotify Premium
     * e com o app do Spotify aberto em algum momento neste celular.
     */
    fun play(uri: String): PlayResult {
        val body = if (uri.startsWith("spotify:track:")) JSONObject().put("uris", org.json.JSONArray().put(uri))
        else JSONObject().put("context_uri", uri)
        val conn = open("/v1/me/player/play", "PUT").apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        return try {
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            when (conn.responseCode) {
                in 200..299 -> PlayResult.Ok
                403 -> PlayResult.NeedsPremium
                404 -> PlayResult.NoDevice
                else -> PlayResult.Failed
            }
        } catch (_: Exception) {
            PlayResult.Failed
        } finally {
            conn.disconnect()
        }
    }

    /* ---------------- rede ---------------- */

    private fun open(path: String, method: String) = (URL("https://api.spotify.com$path").openConnection() as HttpURLConnection).apply {
        requestMethod = method
        connectTimeout = 10_000
        readTimeout = 15_000
        setRequestProperty("Authorization", "Bearer ${token()}")
    }

    private fun get(path: String): JSONObject {
        val conn = open(path, "GET")
        try {
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error("Spotify HTTP $code")
            return JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun post(url: String, form: Map<String, String>): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        try {
            conn.outputStream.use { o -> o.write(form.entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }.toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error("Spotify login HTTP $code")
            return JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun b64url(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
}
