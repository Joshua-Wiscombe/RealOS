package app.realos.stream.data

import kotlinx.serialization.Serializable

// MARK: Catalog

data class Category(val id: String, val name: String, val rawName: String) {
    val isAdult: Boolean
        get() = rawName.lowercase().let { n -> listOf("adult", "xxx", "18+", "porn", "erotic").any { n.contains(it) } }
}

/** A movie or a series: anything with a poster that opens a detail page. */
sealed interface Browsable {
    val id: Int
    val title: String
    val poster: String?
    val categoryId: String
    val sortDate: Long
    val rating: Double?
    val year: String?
    val searchKey: String
    val key: String
    val ref: MediaRef
}

data class Movie(
    override val id: Int,
    override val title: String,
    override val year: String?,
    override val poster: String?,
    override val rating: Double?,
    val added: Long,
    override val categoryId: String,
    val ext: String,
    override val searchKey: String,
) : Browsable {
    override val sortDate get() = added
    override val key get() = "m$id"
    override val ref get() = MediaRef(MediaKind.movie, id.toString(), title, year, poster, null, ext)
}

data class Series(
    override val id: Int,
    override val title: String,
    override val year: String?,
    override val poster: String?,
    val backdrop: String?,
    val plot: String?,
    val genre: String?,
    val cast: String?,
    override val rating: Double?,
    val modified: Long,
    override val categoryId: String,
    override val searchKey: String,
) : Browsable {
    override val sortDate get() = modified
    override val key get() = "s$id"
    override val ref get() = MediaRef(MediaKind.series, id.toString(), title, year, poster, backdrop)
}

data class LiveChannel(
    val id: Int,
    val number: Int,
    val name: String,
    val logo: String?,
    val categoryId: String,
    val searchKey: String,
) {
    val ref get() = MediaRef(MediaKind.live, id.toString(), name, null, logo, null, "m3u8")
}

data class EpgEntry(val title: String, val summary: String?, val start: Long, val end: Long) {
    fun progress(now: Long = System.currentTimeMillis()): Float {
        val total = end - start
        if (total <= 0) return 0f
        return ((now - start).toFloat() / total).coerceIn(0f, 1f)
    }
}

data class MovieInfo(
    val plot: String? = null,
    val cast: String? = null,
    val director: String? = null,
    val genre: String? = null,
    val releaseDate: String? = null,
    val durationSecs: Int? = null,
    val rating: Double? = null,
    val backdrop: String? = null,
    val poster: String? = null,
    val trailer: String? = null,
)

data class Episode(
    val id: String,
    val season: Int,
    val number: Int,
    val title: String,
    val plot: String?,
    val image: String?,
    val durationSecs: Int?,
    val ext: String,
) {
    val code get() = "S$season:E$number"

    fun ref(series: Series, info: SeriesInfo?): MediaRef {
        val label = if (title.startsWith("Episode ")) code else "$code · $title"
        val wide = image ?: info?.backdrop ?: series.backdrop
        return MediaRef(MediaKind.episode, id, series.title, label, wide ?: series.poster, wide, ext, series.id)
    }
}

data class SeriesInfo(
    val plot: String? = null,
    val cast: String? = null,
    val director: String? = null,
    val genre: String? = null,
    val releaseDate: String? = null,
    val rating: Double? = null,
    val backdrop: String? = null,
    val poster: String? = null,
    val trailer: String? = null,
    val episodesBySeason: Map<Int, List<Episode>> = emptyMap(),
) {
    val seasons: List<Int> get() = episodesBySeason.keys.sorted()
    val allEpisodes: List<Episode> get() = seasons.flatMap { episodesBySeason[it].orEmpty() }
}

// MARK: What the person watches (saved to disk)

@Suppress("EnumEntryName")
@Serializable
enum class MediaKind { movie, series, episode, live }

@Serializable
data class MediaRef(
    val kind: MediaKind,
    val itemId: String,
    val title: String,
    val subtitle: String? = null,
    val image: String? = null,
    val backdrop: String? = null,
    val ext: String? = null,
    val seriesId: Int? = null,
) {
    val id get() = "${kind.name}:$itemId"
}

@Serializable
data class WatchProgress(
    val ref: MediaRef,
    val position: Double,
    val duration: Double,
    val updated: Long,
    val queued: Boolean = false,
) {
    val id get() = ref.id
    val fraction get() = if (duration > 0) (position / duration).coerceIn(0.0, 1.0) else 0.0
    val isFinished get() = duration > 0 && position / duration > 0.94
    val remaining get() = maxOf(0.0, duration - position)
    val isResumable get() = queued || (position > 20 && !isFinished)
}

@Serializable
data class Profile(val id: String, val name: String, val color: Int)

@Serializable
data class UserState(
    val favourites: List<MediaRef> = emptyList(),
    val progress: Map<String, WatchProgress> = emptyMap(),
    val recentChannels: List<Int> = emptyList(),
    val favouriteChannels: List<Int> = emptyList(),
    val favouriteLiveCategories: List<String> = emptyList(),
)

@Serializable
data class SavedAccount(val server: String, val username: String, val password: String)

@Serializable
data class AccountPrefs(val hiddenCategories: Map<String, String> = emptyMap())

data class PlayRequest(
    val url: String,
    val ref: MediaRef,
    val isLive: Boolean,
    val startAt: Double = 0.0,
    val upNext: List<MediaRef> = emptyList(),
    val channels: List<Int> = emptyList(),
    val channelListTitle: String? = null,
    val token: Long = System.nanoTime(),
)

// MARK: Genres (for search) and sports

enum class Genre(val label: String, val keywords: List<String>) {
    ACTION("Action", listOf("action")),
    DRAMA("Drama", listOf("drama", "dramas")),
    COMEDY("Comedy", listOf("comedy", "comedies")),
    THRILLER("Thriller", listOf("thriller", "thrillers", "mystery", "crime", "suspense")),
    SCIFI("Sci-fi", listOf("sci fi", "scifi", "science fiction", "fantasy")),
    ROMANCE("Romance", listOf("romance", "romantic")),
    HORROR("Horror", listOf("horror")),
    FAMILY("Family", listOf("family", "kids", "children")),
    ANIMATION("Animation", listOf("animation", "animated", "anime", "cartoon", "cartoons")),
    DOCUMENTARY("Documentary", listOf("documentary", "documentaries", "docu", "docs"));

    fun matches(text: String): Boolean {
        val padded = " " + Titles.searchKey(text) + " "
        return keywords.any { padded.contains(" $it ") }
    }
}

enum class Sport(val title: String, val keywords: List<String>) {
    ALL("All sports", listOf("sport", "sports")),
    FOOTBALL("Football", listOf(
        "football", "soccer", "premier league", "epl", "laliga", "la liga", "serie a", "bundesliga",
        "ligue 1", "uefa", "champions league", "europa league", "mls", "a league", "bein", "fifa", "efl")),
    BASKETBALL("Basketball", listOf("nba", "basketball", "ncaab", "wnba", "euroleague", "nbl")),
    AMERICAN_FOOTBALL("NFL", listOf("nfl", "redzone", "red zone", "american football", "college football", "ncaaf")),
    AUSSIE_RULES("AFL", listOf("afl", "aussie rules", "aflw")),
    RUGBY("Rugby", listOf("rugby", "nrl", "super rugby", "six nations", "league pass rugby")),
    CRICKET("Cricket", listOf("cricket", "ipl", "willow", "big bash", "bbl", "test match")),
    TENNIS("Tennis", listOf("tennis", "atp", "wta", "wimbledon", "roland garros")),
    FIGHTING("Fighting", listOf("ufc", "boxing", "wwe", "mma", "pfl", "bellator", "wrestling", "fight", "fights")),
    MOTORSPORT("Motorsport", listOf(
        "f1", "formula 1", "formula one", "motogp", "nascar", "indycar", "motorsport", "motorsports",
        "racing", "rally", "supercars", "wrc")),
    BASEBALL("Baseball", listOf("mlb", "baseball")),
    HOCKEY("Hockey", listOf("nhl", "hockey")),
    GOLF("Golf", listOf("golf", "pga", "lpga", "liv golf"));

    companion object {
        /** `padded` is a search key with a space at each end. */
        fun matches(padded: String): List<Sport> {
            val out = entries.filter { s -> s != ALL && s.keywords.any { padded.contains(" $it ") } }.toMutableList()
            if (AMERICAN_FOOTBALL in out) out.remove(FOOTBALL)
            return out
        }
    }
}
