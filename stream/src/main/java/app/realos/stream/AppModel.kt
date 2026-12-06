package app.realos.stream

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.realos.stream.data.AccountPrefs
import app.realos.stream.data.AccountStatus
import app.realos.stream.data.Browsable
import app.realos.stream.data.Episode
import app.realos.stream.data.EpgEntry
import app.realos.stream.data.Genre
import app.realos.stream.data.Library
import app.realos.stream.data.LibraryCache
import app.realos.stream.data.LiveChannel
import app.realos.stream.data.MediaKind
import app.realos.stream.data.MediaRef
import app.realos.stream.data.Movie
import app.realos.stream.data.MovieInfo
import app.realos.stream.data.PlayRequest
import app.realos.stream.data.Profile
import app.realos.stream.data.SavedAccount
import app.realos.stream.data.Series
import app.realos.stream.data.SeriesInfo
import app.realos.stream.data.Sport
import app.realos.stream.data.Store
import app.realos.stream.data.Titles
import app.realos.stream.data.UserState
import app.realos.stream.data.WatchProgress
import app.realos.stream.data.XtreamClient
import app.realos.stream.data.XtreamException
import app.realos.stream.player.WatchNext
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab(val title: String) {
    SEARCH("Search"), HOME("Home"), APPS("Apps"), LIVE("Live TV"), SPORTS("Sports"), MOVIES("Movies"), SERIES("Series"), SETTINGS("Settings")
}

sealed interface Phase {
    data object Launching : Phase
    data object SignedOut : Phase
    data object Loading : Phase
    data class Failed(val message: String) : Phase
    data object Ready : Phase
}

sealed interface LiveFilter {
    data object Favourites : LiveFilter
    data object Recent : LiveFilter
    data object All : LiveFilter
    data class Cat(val id: String) : LiveFilter
}

class AppModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication()
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val io = Executors.newSingleThreadExecutor()

    // MARK: Observed state

    var phase by mutableStateOf<Phase>(Phase.Launching); private set
    var tab by mutableStateOf(Tab.HOME); private set
    var loadingStep by mutableStateOf(""); private set
    var signInError by mutableStateOf<String?>(null); private set
    var library by mutableStateOf(Library()); private set
    var status by mutableStateOf<AccountStatus?>(null); private set
    var account by mutableStateOf<SavedAccount?>(null); private set
    var isRefreshing by mutableStateOf(false); private set
    var detail by mutableStateOf<Browsable?>(null)
    var player by mutableStateOf<PlayRequest?>(null); private set
    /** Live TV fills the screen (no nav, no channel panel). Live channels play inside the Live TV page. */
    var liveFullscreen by mutableStateOf(false)
    var showProfiles by mutableStateOf(false)
    var profiles by mutableStateOf<List<Profile>>(emptyList()); private set
    var activeProfileId by mutableStateOf<String?>(null); private set
    var state by mutableStateOf(UserState()); private set
    var hiddenCategories by mutableStateOf<Map<String, String>>(emptyMap()); private set
    var hideAdult by mutableStateOf(prefs.getBoolean("hideAdult", true)); private set
    var autoplayNext by mutableStateOf(prefs.getBoolean("autoplayNext", true)); private set

    var client: XtreamClient? = null; private set
    private var accountDir: File? = null
    private var saveJob: Job? = null
    private val progressBuffer = HashMap<String, WatchProgress>()
    private val seed = Random.nextLong()
    private var pendingLink: MediaRef? = null

    private val movieInfoCache = HashMap<Int, MovieInfo>()
    private val movieInfoJobs = HashMap<Int, Deferred<MovieInfo?>>()
    private val seriesInfoCache = HashMap<Int, SeriesInfo>()
    private val seriesInfoJobs = HashMap<Int, Deferred<SeriesInfo?>>()
    private val epgCache = HashMap<Int, Pair<Long, List<EpgEntry>>>()
    private val epgJobs = HashMap<Int, Deferred<List<EpgEntry>>>()

    init {
        viewModelScope.launch { bootstrap() }
    }

    val activeProfile: Profile? get() = profiles.firstOrNull { it.id == activeProfileId }

    /** Set when a button (rather than the nav) opens a page, so the new page takes the remote. */
    var enterPage = false

    fun open(t: Tab) {
        enterPage = true
        go(t)
    }

    fun go(t: Tab) {
        detail = null
        if (t != Tab.LIVE && player?.isLive == true) player = null
        liveFullscreen = false
        tab = t
    }

    fun toggleHideAdult() {
        hideAdult = !hideAdult
        prefs.edit().putBoolean("hideAdult", hideAdult).apply()
    }

    fun toggleAutoplayNext() {
        autoplayNext = !autoplayNext
        prefs.edit().putBoolean("autoplayNext", autoplayNext).apply()
    }

    // MARK: Sign in and loading

    private suspend fun bootstrap() {
        val saved = withContext(Dispatchers.IO) { Store.loadAccount(ctx) }
        if (saved == null) {
            phase = Phase.SignedOut
            return
        }
        account = saved
        client = XtreamClient(saved.server, saved.username, saved.password)
        loadAccountFiles()
        val dir = accountDir
        val cached = withContext(Dispatchers.IO) {
            dir?.let { LibraryCache.read(it) }?.let { (raw, updated) -> Library.build(raw, updated) }
        }
        if (cached != null && !cached.isEmpty) {
            library = cached
            phase = Phase.Ready
            consumePendingLink()
            viewModelScope.launch { refreshStatus() }
            if (System.currentTimeMillis() - (cached.updated ?: 0L) > 6 * 3600_000L) viewModelScope.launch { refresh() }
        } else {
            phase = Phase.Loading
            refresh()
        }
    }

    suspend fun signIn(server: String, username: String, password: String) {
        signInError = null
        try {
            val (base, user, pass) = XtreamClient.normalize(server, username, password)
            if (user.isEmpty() || pass.isEmpty()) throw XtreamException("Enter your username and password.")
            val c = XtreamClient(base, user, pass)
            val s = c.authenticate()
            val saved = SavedAccount(base, user, pass)
            withContext(Dispatchers.IO) { Store.saveAccount(ctx, saved) }
            client = c
            account = saved
            status = s
            library = Library()
            loadAccountFiles()
            tab = Tab.HOME
            phase = Phase.Loading
            // Not inline: the caller's scope belongs to the sign-in screen, which leaves as soon as phase changes.
            viewModelScope.launch { refresh() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            signInError = XtreamClient.message(e)
        }
    }

    fun retry() {
        phase = Phase.Loading
        viewModelScope.launch { refresh() }
    }

    suspend fun refresh() {
        val c = client ?: return
        if (isRefreshing) return
        isRefreshing = true
        val firstLoad = library.isEmpty
        if (firstLoad) loadingStep = "Connecting to your provider…"
        try {
            val raw = coroutineScope {
                XtreamClient.Endpoint.entries.map { e ->
                    async {
                        val data = c.fetch(e)
                        if (firstLoad) loadingStep = "Got your ${e.label}…"
                        e to data
                    }
                }.awaitAll().toMap()
            }
            if (firstLoad) loadingStep = "Arranging everything…"
            val dir = accountDir
            val now = System.currentTimeMillis()
            library = withContext(Dispatchers.Default) {
                dir?.let { LibraryCache.write(raw, now, it) }
                Library.build(raw, now)
            }
            if (status == null) refreshStatus()
            phase = Phase.Ready
            consumePendingLink()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (firstLoad) phase = Phase.Failed(XtreamClient.message(e))
        } finally {
            isRefreshing = false
        }
    }

    fun refreshInBackground() {
        viewModelScope.launch { refresh() }
    }

    suspend fun refreshStatus() {
        val c = client ?: return
        try {
            status = c.authenticate()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    fun signOut() {
        saveNow()
        player = null
        detail = null
        showProfiles = false
        Store.deleteAccount(ctx)
        account = null
        client = null
        accountDir = null
        status = null
        library = Library()
        state = UserState()
        profiles = emptyList()
        activeProfileId = null
        hiddenCategories = emptyMap()
        movieInfoCache.clear()
        seriesInfoCache.clear()
        epgCache.clear()
        tab = Tab.HOME
        phase = Phase.SignedOut
    }

    // MARK: Files for this account

    private fun loadAccountFiles() {
        val a = account ?: return
        val dir = Store.accountDir(ctx, a)
        accountDir = dir
        hiddenCategories = Store.read<AccountPrefs>(File(dir, "prefs.json"))?.hiddenCategories.orEmpty()
        profiles = Store.read<List<Profile>>(File(dir, "profiles.json"))?.takeIf { it.isNotEmpty() }
            ?: listOf(Profile("main", "Me", 0)).also { saveProfiles(it) }
        val saved = prefs.getString("activeProfile.${dir.name}", null)
        activeProfileId = profiles.firstOrNull { it.id == saved }?.id ?: profiles[0].id
        loadState()
        showProfiles = profiles.size > 1
    }

    private fun stateFile(dir: File) = File(dir, "state-${activeProfileId ?: "main"}.json")

    private fun loadState() {
        progressBuffer.clear()
        state = accountDir?.let { Store.read<UserState>(stateFile(it)) } ?: UserState()
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(1000)
            saveNow()
        }
    }

    fun saveNow() {
        val dir = accountDir ?: return
        var s = state
        if (progressBuffer.isNotEmpty()) s = s.copy(progress = s.progress + progressBuffer)
        if (s.progress.size > 600) {
            s = s.copy(progress = s.progress.values.sortedByDescending { it.updated }.take(600).associateBy { it.id })
        }
        val file = stateFile(dir)
        val accountPrefs = AccountPrefs(hiddenCategories)
        io.execute {
            Store.write(file, s)
            Store.write(File(dir, "prefs.json"), accountPrefs)
        }
    }

    private fun saveProfiles(list: List<Profile> = profiles) {
        val dir = accountDir ?: return
        io.execute { Store.write(File(dir, "profiles.json"), list) }
    }

    // MARK: Profiles

    fun selectProfile(profile: Profile) {
        saveNow()
        activeProfileId = profile.id
        accountDir?.let { prefs.edit().putString("activeProfile.${it.name}", profile.id).apply() }
        loadState()
        showProfiles = false
    }

    fun addProfile(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val used = profiles.map { it.color }.toSet()
        val color = (0 until 12).firstOrNull { it !in used } ?: profiles.size
        profiles = profiles + Profile(UUID.randomUUID().toString(), trimmed.take(20), color)
        saveProfiles()
    }

    fun renameProfile(profile: Profile, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        profiles = profiles.map { if (it.id == profile.id) it.copy(name = trimmed.take(20)) else it }
        saveProfiles()
    }

    fun deleteProfile(profile: Profile) {
        if (profiles.size <= 1) return
        profiles = profiles.filter { it.id != profile.id }
        accountDir?.let { dir -> io.execute { File(dir, "state-${profile.id}.json").delete() } }
        saveProfiles()
        if (profile.id == activeProfileId) {
            activeProfileId = profiles.first().id
            loadState()
        }
    }

    // MARK: What's visible

    fun isVisible(categoryId: String) =
        categoryId !in hiddenCategories && !(hideAdult && categoryId in library.adultCategoryIds)

    fun hideCategory(id: String, name: String) {
        hiddenCategories = hiddenCategories + (id to name)
        scheduleSave()
    }

    fun unhideCategory(id: String) {
        hiddenCategories = hiddenCategories - id
        scheduleSave()
    }

    fun categoryName(id: String): String? = library.categoryNames[id]

    val liveCategories
        get() = library.liveCategories
            .filter { isVisible(it.id) && !library.channelsByCategory[it.id].isNullOrEmpty() }
            .let { visible ->
                val favs = state.favouriteLiveCategories.toSet()
                visible.filter { it.id in favs } + visible.filter { it.id !in favs }
            }

    val movieCategories get() = library.movieCategories.filter { isVisible(it.id) && !library.moviesByCategory[it.id].isNullOrEmpty() }
    val seriesCategories get() = library.seriesCategories.filter { isVisible(it.id) && !library.seriesByCategory[it.id].isNullOrEmpty() }

    val recentMovies: List<Movie> get() = library.moviesByRecent.asSequence().filter { isVisible(it.categoryId) }.take(60).toList()
    val recentSeries: List<Series> get() = library.seriesByRecent.asSequence().filter { isVisible(it.categoryId) }.take(60).toList()

    fun movies(categoryId: String): List<Movie> = library.moviesByCategory[categoryId].orEmpty()
    fun series(categoryId: String): List<Series> = library.seriesByCategory[categoryId].orEmpty()

    fun movies(genre: Genre): List<Movie> {
        val ids = movieCategories.filter { genre.matches(it.rawName) }.map { it.id }.toSet()
        return library.moviesByRecent.filter { it.categoryId in ids }
    }

    fun series(genre: Genre): List<Series> {
        val ids = seriesCategories.filter { genre.matches(it.rawName) }.map { it.id }.toSet()
        return library.seriesByRecent.filter { it.categoryId in ids || (isVisible(it.categoryId) && genre.matches(it.genre.orEmpty())) }
    }

    fun featured(t: Tab): List<Browsable> {
        val rng = java.util.Random(seed + t.ordinal)
        val movies = recentMovies.filter { it.poster != null }.take(18).shuffled(rng)
        val series = recentSeries.filter { it.poster != null || it.backdrop != null }.take(18).shuffled(rng)
        return when (t) {
            Tab.MOVIES -> movies.take(8)
            Tab.SERIES -> (series.filter { it.backdrop != null } + series.filter { it.backdrop == null }).take(8)
            else -> {
                val s = series.filter { it.backdrop != null }.take(4)
                val m = movies.take(8 - s.size)
                val out = ArrayList<Browsable>()
                for (i in 0 until maxOf(s.size, m.size)) {
                    s.getOrNull(i)?.let { out += it }
                    m.getOrNull(i)?.let { out += it }
                }
                out.take(8)
            }
        }
    }

    // MARK: Live TV

    val defaultLiveFilter: LiveFilter
        get() = when {
            state.recentChannels.isNotEmpty() -> LiveFilter.Recent
            liveCategories.isNotEmpty() -> LiveFilter.Cat(liveCategories.first().id)
            else -> LiveFilter.All
        }

    fun channels(filter: LiveFilter): List<LiveChannel> = when (filter) {
        LiveFilter.Recent -> state.recentChannels.mapNotNull { library.channelById[it] }
        LiveFilter.Favourites -> state.favouriteChannels.mapNotNull { library.channelById[it] }
        LiveFilter.All -> library.channels.filter { isVisible(it.categoryId) }
        is LiveFilter.Cat -> library.channelsByCategory[filter.id].orEmpty()
    }

    fun title(filter: LiveFilter): String = when (filter) {
        LiveFilter.Recent -> "Recently Watched"
        LiveFilter.Favourites -> "Favourites"
        LiveFilter.All -> "All Channels"
        is LiveFilter.Cat -> library.categoryNames[filter.id] ?: "Channels"
    }

    val recentChannelList get() = state.recentChannels.mapNotNull { library.channelById[it] }
    val favouriteChannelList get() = state.favouriteChannels.mapNotNull { library.channelById[it] }

    fun isFavourite(channel: LiveChannel) = channel.id in state.favouriteChannels

    fun toggleFavourite(channel: LiveChannel) {
        val list = state.favouriteChannels
        state = state.copy(favouriteChannels = if (channel.id in list) list - channel.id else listOf(channel.id) + list)
        scheduleSave()
    }

    fun isFavouriteCategory(id: String) = id in state.favouriteLiveCategories

    fun toggleFavouriteCategory(id: String) {
        val list = state.favouriteLiveCategories
        state = state.copy(favouriteLiveCategories = if (id in list) list - id else list + id)
        scheduleSave()
    }

    suspend fun nowPlaying(channelId: Int): EpgEntry? {
        val now = System.currentTimeMillis()
        return epg(channelId).firstOrNull { it.start <= now && it.end > now }
    }

    suspend fun epg(channelId: Int): List<EpgEntry> {
        epgCache[channelId]?.let { (at, entries) -> if (System.currentTimeMillis() - at < 600_000) return entries }
        epgJobs[channelId]?.let { return it.await() }
        val c = client ?: return emptyList()
        val job = viewModelScope.async {
            val entries = try { c.shortEpg(channelId) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
            epgCache[channelId] = System.currentTimeMillis() to entries
            epgJobs.remove(channelId)
            entries
        }
        epgJobs[channelId] = job
        return job.await()
    }

    // MARK: Sports

    val availableSports: List<Pair<Sport, Int>>
        get() = Sport.entries.mapNotNull { s -> library.sportChannels[s]?.size?.takeIf { it > 0 }?.let { s to it } }

    fun channels(sport: Sport): List<LiveChannel> =
        library.sportChannels[sport].orEmpty().mapNotNull { library.channelById[it] }.filter { isVisible(it.categoryId) }

    // MARK: Details

    fun cachedMovieInfo(id: Int): MovieInfo? = movieInfoCache[id]

    suspend fun movieInfo(id: Int): MovieInfo? {
        movieInfoCache[id]?.let { return it }
        movieInfoJobs[id]?.let { return it.await() }
        val c = client ?: return null
        val job = viewModelScope.async {
            val info = try { c.movieInfo(id) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            info?.let { movieInfoCache[id] = it }
            movieInfoJobs.remove(id)
            info
        }
        movieInfoJobs[id] = job
        return job.await()
    }

    suspend fun seriesInfo(id: Int): SeriesInfo? {
        seriesInfoCache[id]?.let { return it }
        seriesInfoJobs[id]?.let { return it.await() }
        val c = client ?: return null
        val job = viewModelScope.async {
            val info = try { c.seriesInfo(id) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            info?.let { seriesInfoCache[id] = it }
            seriesInfoJobs.remove(id)
            info
        }
        seriesInfoJobs[id] = job
        return job.await()
    }

    // MARK: Favourites (movies and series)

    fun isFavourite(ref: MediaRef) = state.favourites.any { it.id == ref.id }

    fun toggleFavourite(ref: MediaRef) {
        val list = state.favourites
        state = state.copy(favourites = if (list.any { it.id == ref.id }) list.filter { it.id != ref.id } else listOf(ref) + list)
        scheduleSave()
    }

    /** Recent titles from the categories this profile watches, minus what it has already started. */
    val pickedForYou: List<Browsable>
        get() {
            val watched = state.progress.values.sortedByDescending { it.updated }.take(30)
            val cats = LinkedHashSet<String>()
            val seen = HashSet<String>()
            for (p in watched) {
                seen += p.ref.id
                val id = p.ref.itemId.toIntOrNull()
                when (p.ref.kind) {
                    MediaKind.movie -> id?.let(library.movieById::get)?.let { cats += it.categoryId }
                    MediaKind.episode, MediaKind.series -> p.ref.seriesId?.let(library.seriesById::get)?.let {
                        cats += it.categoryId
                        seen += it.ref.id
                    }
                    MediaKind.live -> {}
                }
            }
            val out = ArrayList<Browsable>()
            for (c in cats.filter(::isVisible).take(4)) {
                out += movies(c).asSequence().filter { it.ref.id !in seen }.take(10)
                out += series(c).asSequence().filter { it.ref.id !in seen }.take(10)
            }
            return out.shuffled(java.util.Random(seed)).take(30)
        }

    val favouriteMovies: List<Movie>
        get() = state.favourites.filter { it.kind == MediaKind.movie }.mapNotNull { it.itemId.toIntOrNull()?.let(library.movieById::get) }
    val favouriteSeries: List<Series>
        get() = state.favourites.filter { it.kind == MediaKind.series }.mapNotNull { it.itemId.toIntOrNull()?.let(library.seriesById::get) }

    // MARK: Watching progress

    fun progress(ref: MediaRef): WatchProgress? = progressBuffer[ref.id] ?: state.progress[ref.id]

    fun progressFraction(ref: MediaRef): Float? {
        val p = progress(ref) ?: return null
        return if (p.isResumable && p.duration > 0) p.fraction.toFloat() else null
    }

    fun seriesStarted(seriesId: Int) = state.progress.values.any { it.ref.seriesId == seriesId }

    val continueWatching: List<WatchProgress>
        get() {
            val seen = HashSet<Int>()
            return state.progress.values
                .filter { it.isResumable }
                .sortedByDescending { it.updated }
                .filter { p -> p.ref.seriesId?.let { seen.add(it) } ?: true }
                .take(20)
        }

    fun removeFromContinueWatching(p: WatchProgress) {
        val sid = p.ref.seriesId
        val removed = state.progress.values.filter { it.id == p.id || (sid != null && it.ref.seriesId == sid && it.isResumable) }
        state = state.copy(progress = state.progress - removed.map { it.id }.toSet())
        WatchNext.remove(ctx, removed.map { it.ref })
        scheduleSave()
    }

    /** `commit = false` while playing (no screen refresh), `true` when the player closes or moves on. */
    fun recordProgress(ref: MediaRef, position: Double, duration: Double, next: MediaRef?, commit: Boolean) {
        if (duration <= 0 || position < 1) return // nothing played (a stream that failed to start isn't "watched")
        val entry = WatchProgress(ref, position, duration, System.currentTimeMillis())
        progressBuffer[ref.id] = entry
        if (entry.isFinished && next != null && (state.progress[next.id]?.position ?: 0.0) < 20) {
            progressBuffer[next.id] = WatchProgress(next, 0.0, 0.0, System.currentTimeMillis() + 1000, queued = true)
        }
        if (commit) flushProgress() else scheduleSave()
    }

    fun flushProgress() {
        if (progressBuffer.isEmpty()) return
        val changed = progressBuffer.values.toList()
        state = state.copy(progress = state.progress + progressBuffer)
        progressBuffer.clear()
        WatchNext.sync(ctx, changed)
        scheduleSave()
    }

    private fun resumePoint(ref: MediaRef): Double {
        val p = progress(ref) ?: return 0.0
        return if (p.position > 20 && !p.isFinished) p.position else 0.0
    }

    // MARK: Playback

    fun play(movie: Movie) {
        val c = client ?: return
        player = PlayRequest(c.movieUrl(movie.id, movie.ext), movie.ref, isLive = false, startAt = resumePoint(movie.ref))
    }

    fun play(channel: LiveChannel, list: List<LiveChannel>, title: String?, fullscreen: Boolean = true) =
        play(channel, list.map { it.id }, title, fullscreen)

    /** Live channels play in the Live TV page; `fullscreen = false` previews behind the channel panel. */
    @JvmName("playIds")
    fun play(channel: LiveChannel, listIds: List<Int>, title: String?, fullscreen: Boolean = true) {
        val c = client ?: return
        val recent = listOf(channel.id) + state.recentChannels.filter { it != channel.id }
        state = state.copy(recentChannels = recent.take(40))
        scheduleSave()
        detail = null
        tab = Tab.LIVE
        liveFullscreen = fullscreen
        player = PlayRequest(c.liveUrl(channel.id), channel.ref, isLive = true,
            channels = listIds.ifEmpty { listOf(channel.id) }, channelListTitle = title)
    }

    fun zap(delta: Int) {
        val req = player ?: return
        if (!req.isLive || req.channels.size < 2) return
        val current = req.ref.itemId.toIntOrNull() ?: return
        val i = req.channels.indexOf(current).takeIf { it >= 0 } ?: return
        val nextId = req.channels[(i + delta + req.channels.size) % req.channels.size]
        val channel = library.channelById[nextId] ?: return
        play(channel, req.channels, req.channelListTitle, liveFullscreen)
    }

    fun play(episode: Episode, series: Series, info: SeriesInfo) {
        val c = client ?: return
        val all = info.allEpisodes
        val index = all.indexOf(episode).coerceAtLeast(0)
        val upNext = all.drop(index + 1).take(40).map { it.ref(series, info) }
        val ref = episode.ref(series, info)
        player = PlayRequest(c.episodeUrl(episode.id, episode.ext), ref, isLive = false, startAt = resumePoint(ref), upNext = upNext)
    }

    fun resumeEpisode(series: Series, info: SeriesInfo): Episode? {
        val all = info.allEpisodes
        if (all.isEmpty()) return null
        val latest = state.progress.values.filter { it.ref.seriesId == series.id }.maxByOrNull { it.updated } ?: return all.first()
        val i = all.indexOfFirst { it.id == latest.ref.itemId }
        if (i < 0) return all.first()
        return if (latest.isFinished) all.getOrNull(i + 1) ?: all[i] else all[i]
    }

    fun playSeries(series: Series) {
        viewModelScope.launch {
            val info = seriesInfo(series.id) ?: return@launch
            resumeEpisode(series, info)?.let { play(it, series, info) }
        }
    }

    fun play(item: Browsable) = when (item) {
        is Movie -> play(item)
        is Series -> playSeries(item)
    }

    fun play(ref: MediaRef) {
        val c = client ?: return
        when (ref.kind) {
            MediaKind.movie -> {
                val id = ref.itemId.toIntOrNull() ?: return
                library.movieById[id]?.let { play(it) }
                    ?: run { player = PlayRequest(c.movieUrl(id, ref.ext ?: "mp4"), ref, isLive = false, startAt = resumePoint(ref)) }
            }
            MediaKind.episode -> {
                val fallback = PlayRequest(c.episodeUrl(ref.itemId, ref.ext ?: "mp4"), ref, isLive = false, startAt = resumePoint(ref))
                val series = ref.seriesId?.let(library.seriesById::get) ?: run { player = fallback; return }
                viewModelScope.launch {
                    val info = seriesInfo(series.id)
                    val ep = info?.allEpisodes?.firstOrNull { it.id == ref.itemId }
                    if (info != null && ep != null) play(ep, series, info) else player = fallback
                }
            }
            MediaKind.series -> ref.itemId.toIntOrNull()?.let(library.seriesById::get)?.let { playSeries(it) }
            MediaKind.live -> ref.itemId.toIntOrNull()?.let(library.channelById::get)?.let {
                play(it, recentChannelList.map { c -> c.id }, "Recently Watched")
            }
        }
    }

    fun playNext() {
        val req = player ?: return
        val next = req.upNext.firstOrNull()
        val c = client
        if (next == null || c == null) {
            closePlayer()
            return
        }
        player = PlayRequest(c.episodeUrl(next.itemId, next.ext ?: "mp4"), next, isLive = false,
            startAt = resumePoint(next), upNext = req.upNext.drop(1))
    }

    fun closePlayer() {
        player = null
    }

    /** Opens a title handed over by the TV's home screen (Watch Next, or the launcher's Now Playing card). */
    fun openLink(json: String) {
        val ref = runCatching { Store.json.decodeFromString(MediaRef.serializer(), json) }.getOrNull() ?: return
        if (phase == Phase.Ready) play(ref) else pendingLink = ref
    }

    private fun consumePendingLink() {
        pendingLink?.let {
            pendingLink = null
            play(it)
        }
    }

    // MARK: Search

    fun <T> search(items: List<T>, query: String, key: (T) -> String, visible: (T) -> Boolean, limit: Int = 240): List<T> {
        val tokens = Titles.searchKey(query).split(' ').filter { it.isNotEmpty() }
        val first = tokens.firstOrNull() ?: return emptyList()
        val hits = ArrayList<Triple<Int, Int, T>>()
        for ((i, item) in items.withIndex()) {
            if (!visible(item)) continue
            val k = key(item)
            if (!tokens.all { k.contains(it) }) continue
            val rank = if (k.startsWith(first)) 0 else if (k.contains(" $first")) 1 else 2
            hits += Triple(rank, i, item)
            if (hits.size >= limit * 4) break
        }
        return hits.sortedWith(compareBy({ it.first }, { it.second })).take(limit).map { it.third }
    }

    override fun onCleared() {
        saveNow()
        io.shutdown()
    }
}
