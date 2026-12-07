package app.realos.stream.data

import android.util.Base64
import android.util.JsonReader
import android.util.JsonToken
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStreamReader
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.UnknownHostException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class AccountStatus(
    val status: String,
    val expires: Long?,
    val maxConnections: Int?,
    val activeConnections: Int?,
    val isTrial: Boolean,
)

class XtreamException(message: String) : Exception(message)

/** Talks to an Xtream Codes panel (player_api.php). Read only: it never changes anything on the account. */
class XtreamClient(val base: String, val username: String, val password: String) {

    enum class Endpoint(val action: String, val label: String) {
        LIVE_CATEGORIES("get_live_categories", "categories"),
        VOD_CATEGORIES("get_vod_categories", "categories"),
        SERIES_CATEGORIES("get_series_categories", "categories"),
        LIVE("get_live_streams", "channels"),
        VOD("get_vod_streams", "movies"),
        SERIES("get_series", "series"),
    }

    suspend fun authenticate(): AccountStatus {
        val obj = J.map(parse(get(api(null))) ?: throw XtreamException(NOT_XTREAM))
        val info = obj["user_info"] as? Map<*, *> ?: throw XtreamException(NOT_XTREAM)
        if ((J.int(info["auth"]) ?: 0) == 0) throw XtreamException(BAD_LOGIN)
        val status = J.str(info["status"]) ?: "Active"
        if (!status.equals("active", ignoreCase = true)) throw XtreamException("Your IPTV account says it is ${status.lowercase()}.")
        return AccountStatus(
            status = status,
            expires = J.long(info["exp_date"])?.takeIf { it > 0 }?.times(1000),
            maxConnections = J.int(info["max_connections"]),
            activeConnections = J.int(info["active_cons"]),
            isTrial = J.int(info["is_trial"]) == 1,
        )
    }

    suspend fun fetch(endpoint: Endpoint): ByteArray = get(api(endpoint.action))

    suspend fun movieInfo(id: Int): MovieInfo {
        val obj = J.map(parse(get(api("get_vod_info", "vod_id" to id.toString()))))
        val info = J.map(obj["info"])
        return MovieInfo(
            plot = J.str(info["plot"]) ?: J.str(info["description"]),
            cast = J.str(info["cast"]) ?: J.str(info["actors"]),
            director = J.str(info["director"]),
            genre = J.str(info["genre"]),
            releaseDate = J.str(info["releasedate"]) ?: J.str(info["release_date"]),
            durationSecs = J.int(info["duration_secs"]),
            rating = J.double(info["rating"])?.takeIf { it > 0 },
            backdrop = J.strings(info["backdrop_path"]).firstNotNullOfOrNull { lenientUrl(it) },
            poster = lenientUrl(J.str(info["movie_image"]) ?: J.str(info["cover_big"])),
            trailer = J.str(info["youtube_trailer"]),
        )
    }

    suspend fun seriesInfo(id: Int): SeriesInfo {
        val obj = J.map(parse(get(api("get_series_info", "series_id" to id.toString()))))
        val info = J.map(obj["info"])
        val bySeason = HashMap<Int, MutableList<Episode>>()
        fun add(e: Map<*, *>, seasonHint: Int?) {
            val eid = J.str(e["id"]) ?: return
            val einfo = J.map(e["info"])
            val season = J.int(e["season"]) ?: seasonHint ?: 1
            val number = J.int(e["episode_num"]) ?: ((bySeason[season]?.size ?: 0) + 1)
            bySeason.getOrPut(season) { mutableListOf() } += Episode(
                id = eid,
                season = season,
                number = number,
                title = Titles.episodeTitle(J.str(e["title"]), number),
                plot = J.str(einfo["plot"]),
                image = lenientUrl(J.str(einfo["movie_image"])),
                durationSecs = J.int(einfo["duration_secs"]),
                ext = (J.str(e["container_extension"]) ?: "mp4").lowercase(),
            )
        }
        when (val eps = obj["episodes"]) {
            is Map<*, *> -> for ((k, v) in eps) (v as? List<*>)?.forEach { e -> (e as? Map<*, *>)?.let { add(it, (k as? String)?.toIntOrNull()) } }
            is List<*> -> for (v in eps) when (v) {
                is List<*> -> v.forEach { e -> (e as? Map<*, *>)?.let { add(it, null) } }
                is Map<*, *> -> add(v, null)
            }
        }
        return SeriesInfo(
            plot = J.str(info["plot"]),
            cast = J.str(info["cast"]),
            director = J.str(info["director"]),
            genre = J.str(info["genre"]),
            releaseDate = J.str(info["releaseDate"]) ?: J.str(info["release_date"]),
            rating = J.double(info["rating"])?.takeIf { it > 0 },
            backdrop = J.strings(info["backdrop_path"]).firstNotNullOfOrNull { lenientUrl(it) },
            poster = lenientUrl(J.str(info["cover"])),
            trailer = J.str(info["youtube_trailer"]),
            episodesBySeason = bySeason.mapValues { (_, list) -> list.sortedBy { it.number } },
        )
    }

    suspend fun shortEpg(streamId: Int, limit: Int = 4): List<EpgEntry> {
        val obj = J.map(parse(get(api("get_short_epg", "stream_id" to streamId.toString(), "limit" to limit.toString()))))
        val list = obj["epg_listings"] as? List<*> ?: return emptyList()
        return list.mapNotNull { item ->
            val e = item as? Map<*, *> ?: return@mapNotNull null
            val start = J.long(e["start_timestamp"])?.times(1000) ?: parseDate(J.str(e["start"])) ?: return@mapNotNull null
            val end = J.long(e["stop_timestamp"])?.times(1000) ?: parseDate(J.str(e["end"])) ?: return@mapNotNull null
            EpgEntry(unbase64(J.str(e["title"])) ?: "On now", unbase64(J.str(e["description"])), start, end)
        }
    }

    // MARK: Stream addresses

    fun liveUrl(id: Int, ext: String = "m3u8") = stream("live", "$id.$ext")
    fun movieUrl(id: Int, ext: String) = stream("movie", "$id.$ext")
    fun episodeUrl(id: String, ext: String) = stream("series", "$id.$ext")

    private fun stream(kind: String, file: String) = "$base/$kind/${enc(username)}/${enc(password)}/$file"

    private fun api(action: String?, vararg extra: Pair<String, String>): String {
        val q = StringBuilder("username=${enc(username)}&password=${enc(password)}")
        if (action != null) q.append("&action=").append(action)
        for ((k, v) in extra) q.append('&').append(k).append('=').append(enc(v))
        return "$base/player_api.php?$q"
    }

    private suspend fun get(url: String): ByteArray = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).header("User-Agent", USER_AGENT).build()).execute().use { r ->
            if (r.code == 401 || r.code == 403) throw XtreamException(BAD_LOGIN)
            // Many panels hide player_api.php behind a 404 when the login doesn't match.
            if (r.code == 404) throw XtreamException("The server didn't recognise that username and password (error 404). They're case-sensitive.")
            if (!r.isSuccessful) throw XtreamException("The server answered with error ${r.code}.")
            r.body?.bytes() ?: ByteArray(0)
        }
    }

    companion object {
        const val USER_AGENT = "RealStream/0.1 (Android TV)"
        private const val BAD_SERVER = "That server address doesn't look right. It usually looks like http://provider.com:8080."
        private const val BAD_LOGIN = "The server didn't accept that username and password."
        private const val NOT_XTREAM = "That server answered, but not like an Xtream Codes server. Check the address and the port."

        private val http = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.MINUTES)
            .build()

        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

        /**
         * Accepts "host:port", "http://host:port/", a player_api.php URL or a whole M3U link
         * (get.php?username=…&password=…), and returns the base URL plus the login.
         */
        fun normalize(server: String, username: String, password: String): Triple<String, String, String> {
            var s = server.trim()
            if (s.isEmpty()) throw XtreamException(BAD_SERVER)
            if (!s.contains("://")) s = "http://$s"
            val uri = try { URI(s) } catch (e: Exception) { throw XtreamException(BAD_SERVER) }
            val host = uri.host?.takeIf { it.isNotEmpty() } ?: throw XtreamException(BAD_SERVER)
            val query = uri.rawQuery.orEmpty().split('&').filter { it.contains('=') }.associate {
                val i = it.indexOf('=')
                URLDecoder.decode(it.substring(0, i), "UTF-8") to URLDecoder.decode(it.substring(i + 1), "UTF-8")
            }
            val user = username.trim().ifEmpty { query["username"].orEmpty() }
            val pass = password.trim('\n', '\r').ifEmpty { query["password"].orEmpty() }
            val path = uri.rawPath.orEmpty().replace(Regex("/[^/]*\\.php$"), "").trimEnd('/')
            val port = if (uri.port != -1) ":${uri.port}" else ""
            return Triple("${uri.scheme}://$host$port$path", user, pass)
        }

        fun message(e: Throwable): String = when (e) {
            is XtreamException -> e.message ?: "Your provider sent an answer RealStream couldn't read. Try again, or check the server address."
            is SocketTimeoutException -> "The server took too long to answer."
            is UnknownHostException -> "Couldn't reach the server. Check the address, the port and your internet connection."
            is SSLException -> "The server's secure connection failed. Try the address with http:// instead of https://."
            is IOException -> "Couldn't reach the server. Check the address, the port and your internet connection."
            else -> e.message ?: "Your provider sent an answer RealStream couldn't read. Try again, or check the server address."
        }

        private fun parseDate(s: String?): Long? = s?.let {
            runCatching { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).parse(it)?.time }.getOrNull()
        }

        /** EPG titles usually come base64-encoded; plain text that happens to look like base64 is kept. */
        private fun unbase64(s: String?): String? {
            if (s.isNullOrEmpty()) return null
            val bytes = runCatching { Base64.decode(s, Base64.DEFAULT) }.getOrNull() ?: return s
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val text = try { decoder.decode(ByteBuffer.wrap(bytes)).toString() } catch (e: CharacterCodingException) { return s }
            return text.takeIf { t -> t.isNotBlank() && t.none { it.isISOControl() && it != '\n' && it != '\r' && it != '\t' } } ?: s
        }
    }
}

// MARK: Forgiving JSON (Xtream panels disagree about whether numbers are strings)

/** Parses JSON into maps, lists and strings (numbers and booleans become their text). Null if it isn't JSON. */
fun parse(bytes: ByteArray): Any? {
    if (bytes.isEmpty()) return null
    return try {
        JsonReader(InputStreamReader(ByteArrayInputStream(bytes), Charsets.UTF_8)).use { r ->
            r.isLenient = true
            readValue(r)
        }
    } catch (e: Exception) {
        null
    }
}

/** Calls [each] for every object in a provider list, which is an array of objects or an object of objects. */
fun forEachObject(bytes: ByteArray?, each: (Map<*, *>) -> Unit) {
    if (bytes == null || bytes.isEmpty()) return
    try {
        JsonReader(InputStreamReader(ByteArrayInputStream(bytes), Charsets.UTF_8)).use { r ->
            r.isLenient = true
            when (r.peek()) {
                JsonToken.BEGIN_ARRAY -> {
                    r.beginArray()
                    while (r.hasNext()) (readValue(r) as? Map<*, *>)?.let(each)
                    r.endArray()
                }
                JsonToken.BEGIN_OBJECT -> {
                    r.beginObject()
                    while (r.hasNext()) {
                        r.nextName()
                        (readValue(r) as? Map<*, *>)?.let(each)
                    }
                    r.endObject()
                }
                else -> Unit
            }
        }
    } catch (e: Exception) {
        // A truncated or broken answer: keep whatever was read before the error.
    }
}

private fun readValue(r: JsonReader): Any? = when (r.peek()) {
    JsonToken.BEGIN_OBJECT -> {
        val m = HashMap<String, Any?>()
        r.beginObject()
        while (r.hasNext()) {
            val k = r.nextName()
            m[k] = readValue(r)
        }
        r.endObject()
        m
    }
    JsonToken.BEGIN_ARRAY -> {
        val l = ArrayList<Any?>()
        r.beginArray()
        while (r.hasNext()) l.add(readValue(r))
        r.endArray()
        l
    }
    JsonToken.STRING, JsonToken.NUMBER -> r.nextString()
    JsonToken.BOOLEAN -> if (r.nextBoolean()) "1" else "0"
    JsonToken.NULL -> {
        r.nextNull()
        null
    }
    else -> {
        r.skipValue()
        null
    }
}

object J {
    fun str(v: Any?): String? = (v as? String)?.trim()?.ifEmpty { null }
    fun int(v: Any?): Int? = str(v)?.let { it.toIntOrNull() ?: it.toDoubleOrNull()?.toInt() }
    fun long(v: Any?): Long? = str(v)?.let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() }
    fun double(v: Any?): Double? = str(v)?.toDoubleOrNull()
    fun strings(v: Any?): List<String> = if (v is List<*>) v.mapNotNull { str(it) } else listOfNotNull(str(v))
    fun map(v: Any?): Map<*, *> = v as? Map<*, *> ?: emptyMap<String, Any?>()
}
