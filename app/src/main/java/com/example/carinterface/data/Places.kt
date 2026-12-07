package com.example.carinterface.data

import org.json.JSONArray
import org.json.JSONObject

/** Um ponto que o motorista salvou por voz ("salva esse lugar como academia"). */
data class SavedPlace(val name: String, val lat: Double, val lon: Double)

/** Um lugar onde o carro ficou parado alguns minutos; vira o histórico de lugares frequentes. */
data class Visit(val name: String, val lat: Double, val lon: Double, val count: Int, val lastMs: Long)

/** Guarda os lugares no SettingsStore (cifrado, só neste celular). */
class PlaceBook(private val store: SettingsStore) {

    var saved: List<SavedPlace> = load("places") { o -> SavedPlace(o.getString("n"), o.getDouble("a"), o.getDouble("o")) }
        private set
    var visits: List<Visit> = load("visits") { o ->
        Visit(o.getString("n"), o.getDouble("a"), o.getDouble("o"), o.optInt("c", 1), o.optLong("t"))
    }
        private set

    fun save(name: String, lat: Double, lon: Double) {
        saved = listOf(SavedPlace(name, lat, lon)) + saved.filter { normalizeName(it.name) != normalizeName(name) }
        write("places", saved.map { JSONObject().put("n", it.name).put("a", it.lat).put("o", it.lon) })
    }

    fun remove(name: String): Boolean {
        val before = saved.size
        saved = saved.filter { normalizeName(it.name) != normalizeName(name) }
        write("places", saved.map { JSONObject().put("n", it.name).put("a", it.lat).put("o", it.lon) })
        return saved.size != before
    }

    /** Registra uma parada; se já houver uma a menos de 150 m, só soma a visita. */
    fun visit(name: String, lat: Double, lon: Double) {
        val now = System.currentTimeMillis()
        val near = visits.firstOrNull { distanceM(it.lat, it.lon, lat, lon) < 150 }
        visits = if (near != null) {
            listOf(near.copy(count = near.count + 1, lastMs = now)) + visits.filter { it !== near }
        } else {
            (listOf(Visit(name, lat, lon, 1, now)) + visits).take(80)
        }
        write("visits", visits.map {
            JSONObject().put("n", it.name).put("a", it.lat).put("o", it.lon).put("c", it.count).put("t", it.lastMs)
        })
    }

    /** Procura por nome: primeiro os salvos, depois o histórico. */
    fun find(query: String): Place? {
        val q = normalizeName(query)
        if (q.isBlank()) return null
        saved.firstOrNull { normalizeName(it.name) == q }?.let { return Place(it.name, it.lat, it.lon) }
        saved.firstOrNull { normalizeName(it.name).contains(q) || q.contains(normalizeName(it.name)) }
            ?.let { return Place(it.name, it.lat, it.lon) }
        visits.sortedByDescending { it.count }.firstOrNull { normalizeName(it.name) == q || normalizeName(it.name).contains(q) }
            ?.let { return Place(it.name, it.lat, it.lon) }
        return null
    }

    fun frequent(limit: Int = 8): List<Visit> = visits.sortedByDescending { it.count }.take(limit)

    private fun <T> load(key: String, read: (JSONObject) -> T): List<T> = runCatching {
        val a = JSONArray(store.getString(key).ifBlank { "[]" })
        (0 until a.length()).mapNotNull { runCatching { read(a.getJSONObject(it)) }.getOrNull() }
    }.getOrDefault(emptyList())

    private fun write(key: String, items: List<JSONObject>) {
        store.putString(key, JSONArray().apply { items.forEach { put(it) } }.toString())
    }
}

fun normalizeName(s: String): String =
    java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace(Regex("^(o |a |os |as |na |no |pra |para |ate )"), "")
        .trim()

/** Nome curto do lugar onde o carro está (estabelecimento ou rua), pelo Photon. */
fun reversePlace(lat: Double, lon: Double): String? {
    val f = JSONObject(httpGet("https://photon.komoot.io/reverse?lat=$lat&lon=$lon&lang=default"))
        .getJSONArray("features")
    if (f.length() == 0) return null
    val p = f.getJSONObject(0).getJSONObject("properties")
    val name = p.optString("name").takeIf { it.isNotBlank() }
    val street = p.optString("street").takeIf { it.isNotBlank() }?.let { s ->
        p.optString("housenumber").takeIf { it.isNotBlank() }?.let { "$s, $it" } ?: s
    }
    return name ?: street
}
