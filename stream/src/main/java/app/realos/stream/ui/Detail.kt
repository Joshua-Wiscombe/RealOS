package app.realos.stream.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Theaters
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.realos.stream.AppModel
import app.realos.stream.data.Browsable
import app.realos.stream.data.Episode
import app.realos.stream.data.Fmt
import app.realos.stream.data.MediaRef
import app.realos.stream.data.Movie
import app.realos.stream.data.MovieInfo
import app.realos.stream.data.Series
import app.realos.stream.data.SeriesInfo
import app.realos.stream.data.Titles

/** A title's page: its artwork full screen with everything along the bottom left. */
@Composable
fun DetailOverlay(model: AppModel, item: Browsable, memory: FocusMemory) {
    BackHandler { model.detail = null }
    Layer(memory, trap = true, Modifier.background(C.bg)) {
        when (item) {
            is Movie -> MovieDetail(model, item)
            is Series -> SeriesDetail(model, item)
        }
        CircleIconButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, { model.detail = null }, Modifier.padding(start = 22.dp, top = 20.dp), size = 34.dp)
    }
}

@Composable
private fun Backdrop(backdrop: String?, poster: String?) {
    HeroArt(backdrop, poster)
    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.75f), 0.45f to Color.Black.copy(alpha = 0.25f), 0.75f to Color.Transparent)))
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 0.75f to Color.Black.copy(alpha = 0.55f), 1f to Color.Black.copy(alpha = 0.92f))))
}

@Composable
private fun DetailTitle(title: String) {
    Txt(title, 36.sp, weight = FontWeight.ExtraBold, spacing = (-0.6).sp, maxLines = 2, lineHeight = 38.sp, modifier = Modifier.widthIn(max = 520.dp))
}

@Composable
private fun FavouriteButton(model: AppModel, ref: MediaRef) {
    val on = model.isFavourite(ref)
    CircleIconButton(if (on) Icons.Filled.Star else Icons.Filled.StarBorder, { model.toggleFavourite(ref) }, size = 32.dp, active = on)
}

@Composable
private fun TrailerButton(code: String?) {
    val ctx = LocalContext.current
    val url = code?.trim()?.takeIf { it.isNotEmpty() }?.let { if (it.startsWith("http")) it else "https://www.youtube.com/watch?v=$it" } ?: return
    CircleIconButton(Icons.Filled.Theaters, {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }, size = 32.dp)
}

private fun genre(s: String?) = s?.split(',')?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }

@Composable
private fun MovieDetail(model: AppModel, movie: Movie) {
    var info by remember(movie.id) { mutableStateOf<MovieInfo?>(model.cachedMovieInfo(movie.id)) }
    LaunchedEffect(movie.id) { info = model.movieInfo(movie.id) }
    val playReq = remember { FocusRequester() }
    LaunchedEffect(Unit) { playReq.focusSoon() }
    val progress = model.progress(movie.ref)
    val meta = buildList {
        genre(info?.genre)?.let { add(it) }
        (movie.year ?: info?.releaseDate?.let(Titles::yearIn))?.let { add(it) }
        Fmt.rating(movie.rating ?: info?.rating)?.let { add("★ $it") }
        Fmt.duration(info?.durationSecs)?.let { add(it) }
    }
    Backdrop(info?.backdrop, info?.poster ?: movie.poster)
    Column(Modifier.fillMaxSize().padding(start = 40.dp, bottom = 34.dp), verticalArrangement = Arrangement.Bottom) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DetailTitle(movie.title)
            if (meta.isNotEmpty()) MetaLine(meta, 12.sp)
            info?.plot?.let { Txt(it, 12.sp, color = Color.White.copy(alpha = 0.82f), maxLines = 3, lineHeight = 17.sp, modifier = Modifier.widthIn(max = 480.dp)) }
            if (progress != null && progress.isResumable && progress.duration > 0) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ProgressBar(progress.fraction.toFloat(), Modifier.width(180.dp), height = 3.dp)
                    Txt(Fmt.remaining(progress.remaining), 11.sp, weight = FontWeight.Medium, color = C.dim)
                }
            }
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(if (progress?.isResumable == true) "Resume" else "Play", { model.play(movie) }, Modifier.widthIn(min = 150.dp),
                    icon = Icons.Filled.PlayArrow, height = 32.dp, focusRequester = playReq)
                FavouriteButton(model, movie.ref)
                TrailerButton(info?.trailer)
            }
        }
    }
}

@Composable
private fun SeriesDetail(model: AppModel, series: Series) {
    var info by remember(series.id) { mutableStateOf<SeriesInfo?>(null) }
    var loaded by remember(series.id) { mutableStateOf(false) }
    var season by remember(series.id) { mutableStateOf<Int?>(null) }
    val playReq = remember { FocusRequester() }
    val rowState = rememberLazyListState()
    LaunchedEffect(Unit) { playReq.focusSoon() }
    LaunchedEffect(series.id) {
        val i = model.seriesInfo(series.id)
        info = i
        loaded = true
        if (i != null) {
            val resume = model.resumeEpisode(series, i)
            season = resume?.season ?: i.seasons.firstOrNull()
            val index = i.episodesBySeason[season]?.indexOf(resume) ?: -1
            if (index > 0) rowState.scrollToItem(index)
        }
    }
    val i = info
    val resume = i?.let { model.resumeEpisode(series, it) }
    val playLabel = when {
        resume == null -> "Play"
        model.seriesStarted(series.id) -> "Continue S${resume.season}E${resume.number}"
        else -> "Play S${resume.season}E${resume.number}"
    }
    val meta = buildList {
        genre(i?.genre ?: series.genre)?.let { add(it) }
        series.year?.let { add(it) }
        Fmt.rating(series.rating ?: i?.rating)?.let { add("★ $it") }
        if (i != null && i.seasons.isNotEmpty()) add(Fmt.count(i.seasons.size, "season"))
    }
    Backdrop(i?.backdrop ?: series.backdrop, series.poster ?: i?.poster)
    Column(Modifier.fillMaxSize().padding(bottom = 22.dp), verticalArrangement = Arrangement.Bottom) {
        Column(Modifier.padding(start = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DetailTitle(series.title)
            if (meta.isNotEmpty()) MetaLine(meta, 12.sp)
            (i?.plot ?: series.plot)?.let { Txt(it, 12.sp, color = Color.White.copy(alpha = 0.82f), maxLines = 2, lineHeight = 17.sp, modifier = Modifier.widthIn(max = 480.dp)) }
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(playLabel, { if (i != null && resume != null) model.play(resume, series, i) }, icon = Icons.Filled.PlayArrow,
                    height = 32.dp, enabled = resume != null, focusRequester = playReq)
                FavouriteButton(model, series.ref)
                TrailerButton(i?.trailer)
            }
        }
        if (i != null && i.seasons.size > 1) {
            LazyRow(contentPadding = PaddingValues(horizontal = 40.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(i.seasons, key = { it }) { s ->
                    SeasonTab("Season $s", s == season) { season = s }
                }
            }
        } else {
            Box(Modifier.padding(top = 10.dp))
        }
        val episodes = season?.let { i?.episodesBySeason?.get(it) }.orEmpty()
        when {
            !loaded -> Spinner(Modifier.padding(start = 40.dp, top = 20.dp, bottom = 40.dp))
            episodes.isEmpty() -> Txt("Your provider hasn't listed any episodes for this series.", 12.sp, color = C.dim,
                modifier = Modifier.padding(start = 40.dp, top = 10.dp, bottom = 30.dp))
            else -> LazyRow(state = rowState, contentPadding = PaddingValues(horizontal = 40.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                itemsIndexed(episodes, key = { _, e -> e.id }) { _, ep ->
                    EpisodeCard(model, ep, series, i!!) { model.play(ep, series, i) }
                }
            }
        }
    }
}

@Composable
private fun SeasonTab(title: String, selected: Boolean, onClick: () -> Unit) {
    Focusable(
        onClick, Modifier, shape = RoundedCornerShape(50), scale = 1.06f, border = null,
        color = if (selected) Color.Black.copy(alpha = 0.55f) else Color.Transparent, focusedColor = C.cream,
    ) { focused ->
        Txt(title, 12.sp, weight = FontWeight.SemiBold, maxLines = 1,
            color = when {
                focused -> C.ink
                selected -> Color.White
                else -> Color.White.copy(alpha = 0.6f)
            },
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
    }
}

@Composable
private fun EpisodeCard(model: AppModel, ep: Episode, series: Series, info: SeriesInfo, onClick: () -> Unit) {
    val progress = model.progress(ep.ref(series, info))
    Focusable(onClick, Modifier.width(186.dp).aspectRatio(16f / 9f), shape = RoundedCornerShape(12.dp), scale = 1.06f) {
        RemoteImage(ep.image ?: info.backdrop ?: series.backdrop ?: series.poster, Modifier.fillMaxSize()) { FallbackArt(null) }
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                .padding(start = 9.dp, end = 9.dp, top = 16.dp, bottom = 7.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (progress != null && progress.duration > 0) ProgressBar(progress.fraction.toFloat(), height = 2.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt("E${ep.number}", 10.sp, weight = FontWeight.Bold, color = C.gold)
                Txt("·", 10.sp, color = C.faint)
                Txt(ep.title, 10.sp, weight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                Fmt.duration(ep.durationSecs)?.let {
                    Txt("·", 10.sp, color = C.faint)
                    Txt(it, 10.sp, color = C.dim, maxLines = 1)
                }
            }
        }
    }
}
