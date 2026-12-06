package app.realos.stream.data

import app.realos.stream.data.XtreamClient.Endpoint
import java.io.File

/** Everything the provider lists, decoded and indexed once (off the main thread). */
class Library(
    val liveCategories: List<Category> = emptyList(),
    val movieCategories: List<Category> = emptyList(),
    val seriesCategories: List<Category> = emptyList(),
    val channels: List<LiveChannel> = emptyList(),
    val moviesByRecent: List<Movie> = emptyList(),
    val seriesByRecent: List<Series> = emptyList(),
    val channelsByCategory: Map<String, List<LiveChannel>> = emptyMap(),
    val moviesByCategory: Map<String, List<Movie>> = emptyMap(),
    val seriesByCategory: Map<String, List<Series>> = emptyMap(),
    val channelById: Map<Int, LiveChannel> = emptyMap(),
    val movieById: Map<Int, Movie> = emptyMap(),
    val seriesById: Map<Int, Series> = emptyMap(),
    val categoryNames: Map<String, String> = emptyMap(),
    val adultCategoryIds: Set<String> = emptySet(),
    val sportChannels: Map<Sport, List<Int>> = emptyMap(),
    val updated: Long? = null,
) {
    val isEmpty get() = channels.isEmpty() && moviesByRecent.isEmpty() && seriesByRecent.isEmpty()

    companion object {
        fun build(raw: Map<Endpoint, ByteArray>, updated: Long): Library {
            val live = categories(raw[Endpoint.LIVE_CATEGORIES])
            val vod = categories(raw[Endpoint.VOD_CATEGORIES])
            val ser = categories(raw[Endpoint.SERIES_CATEGORIES])

            val channels = ArrayList<LiveChannel>()
            forEachObject(raw[Endpoint.LIVE]) { m ->
                val id = J.int(m["stream_id"]) ?: 0
                val name = J.str(m["name"]) ?: "Channel"
                if (id != 0 && !Titles.isSeparator(name)) {
                    channels += LiveChannel(id, J.int(m["num"]) ?: 0, Titles.channel(name), lenientUrl(J.str(m["stream_icon"])),
                        J.str(m["category_id"]).orEmpty(), Titles.searchKey(name))
                }
            }
            val movies = ArrayList<Movie>()
            forEachObject(raw[Endpoint.VOD]) { m -> movie(m)?.let { movies += it } }
            val series = ArrayList<Series>()
            forEachObject(raw[Endpoint.SERIES]) { m -> series(m)?.let { series += it } }
            movies.sortByDescending { it.sortDate }
            series.sortByDescending { it.sortDate }

            val names = HashMap<String, String>()
            val adult = HashSet<String>()
            for (c in live + vod + ser) {
                names[c.id] = c.name
                if (c.isAdult) adult += c.id
            }

            // Sports: by keywords in the channel name and its category name.
            val liveKeys = live.associate { it.id to Titles.searchKey(it.rawName) }
            val sports = HashMap<Sport, MutableList<Int>>()
            for (ch in channels) {
                if (ch.categoryId in adult) continue
                val padded = " ${ch.searchKey} ${liveKeys[ch.categoryId].orEmpty()} "
                val found = Sport.matches(padded)
                for (s in found) sports.getOrPut(s) { mutableListOf() } += ch.id
                if (found.isNotEmpty() || Sport.ALL.keywords.any { padded.contains(" $it ") }) {
                    sports.getOrPut(Sport.ALL) { mutableListOf() } += ch.id
                }
            }

            return Library(
                liveCategories = live,
                movieCategories = vod,
                seriesCategories = ser,
                channels = channels,
                moviesByRecent = movies,
                seriesByRecent = series,
                channelsByCategory = channels.groupBy { it.categoryId },
                moviesByCategory = movies.groupBy { it.categoryId },
                seriesByCategory = series.groupBy { it.categoryId },
                channelById = channels.associateBy { it.id },
                movieById = movies.associateBy { it.id },
                seriesById = series.associateBy { it.id },
                categoryNames = names,
                adultCategoryIds = adult,
                sportChannels = sports,
                updated = updated,
            )
        }

        private fun categories(bytes: ByteArray?): List<Category> {
            val out = ArrayList<Category>()
            forEachObject(bytes) { m ->
                val raw = J.str(m["category_name"]) ?: "Other"
                out += Category(J.str(m["category_id"]) ?: raw, Titles.categoryName(raw), raw)
            }
            return out
        }

        private fun movie(m: Map<*, *>): Movie? {
            val id = J.int(m["stream_id"]) ?: return null
            if (id == 0) return null
            val (title, y) = Titles.clean(J.str(m["name"]) ?: J.str(m["title"]) ?: "Untitled")
            val year = y ?: J.str(m["year"])?.let(Titles::yearIn) ?: J.str(m["release_date"])?.let(Titles::yearIn)
            return Movie(
                id = id,
                title = title,
                year = year,
                poster = lenientUrl(J.str(m["stream_icon"]) ?: J.str(m["cover"])),
                rating = J.double(m["rating"])?.takeIf { it > 0 },
                added = (J.long(m["added"]) ?: 0L) * 1000,
                categoryId = J.str(m["category_id"]).orEmpty(),
                ext = (J.str(m["container_extension"]) ?: "mp4").lowercase(),
                searchKey = Titles.searchKey(title + " " + year.orEmpty()),
            )
        }

        private fun series(m: Map<*, *>): Series? {
            val id = J.int(m["series_id"]) ?: return null
            if (id == 0) return null
            val (title, y) = Titles.clean(J.str(m["name"]) ?: J.str(m["title"]) ?: "Untitled")
            val year = y ?: J.str(m["releaseDate"])?.let(Titles::yearIn)
                ?: J.str(m["release_date"])?.let(Titles::yearIn)
                ?: J.str(m["year"])?.let(Titles::yearIn)
            val genre = J.str(m["genre"])
            return Series(
                id = id,
                title = title,
                year = year,
                poster = lenientUrl(J.str(m["cover"])),
                backdrop = J.strings(m["backdrop_path"]).firstNotNullOfOrNull { lenientUrl(it) },
                plot = J.str(m["plot"]),
                genre = genre,
                cast = J.str(m["cast"]),
                rating = J.double(m["rating"])?.takeIf { it > 0 },
                modified = (J.long(m["last_modified"]) ?: 0L) * 1000,
                categoryId = J.str(m["category_id"]).orEmpty(),
                searchKey = Titles.searchKey(title + " " + year.orEmpty() + " " + genre.orEmpty()),
            )
        }
    }
}

/** The raw provider answers, kept on disk so the app opens instantly next time. */
object LibraryCache {
    fun write(raw: Map<Endpoint, ByteArray>, updated: Long, dir: File) {
        val folder = File(dir, "cache").apply { mkdirs() }
        for ((endpoint, data) in raw) Store.writeAtomic(File(folder, endpoint.action + ".json"), data)
        Store.writeAtomic(File(folder, "updated.txt"), updated.toString().toByteArray())
    }

    fun read(dir: File): Pair<Map<Endpoint, ByteArray>, Long>? {
        val folder = File(dir, "cache")
        val updated = runCatching { File(folder, "updated.txt").readText().trim().toLong() }.getOrNull() ?: return null
        val raw = HashMap<Endpoint, ByteArray>()
        for (e in Endpoint.entries) {
            val f = File(folder, e.action + ".json")
            if (!f.exists()) return null
            raw[e] = f.readBytes()
        }
        return raw to updated
    }
}
