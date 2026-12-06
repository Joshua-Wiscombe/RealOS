package app.realos.stream.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.realos.stream.AppModel
import app.realos.stream.data.Genre
import app.realos.stream.data.LiveChannel
import app.realos.stream.data.Movie
import app.realos.stream.data.Series
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private enum class Scope(val label: String, val prompt: String) {
    MOVIES("Movies", "Search movies…"), SERIES("Series", "Search series…"), CHANNELS("Channels", "Search channels…")
}

private class Results(val movies: List<Movie>, val series: List<Series>, val channels: List<LiveChannel>)

/** Search box and scope chips, genre tiles, then a poster grid (recently added until something is typed). */
@Composable
fun SearchPage(model: AppModel) {
    var query by rememberSaveable { mutableStateOf("") }
    var scope by rememberSaveable { mutableStateOf(Scope.MOVIES) }
    var genre by remember { mutableStateOf<Genre?>(null) }
    var results by remember { mutableStateOf(Results(emptyList(), emptyList(), emptyList())) }

    LaunchedEffect(query, genre, model.library, model.hiddenCategories, model.hideAdult) {
        delay(140)
        val q = query.trim()
        results = withContext(Dispatchers.Default) {
            val movies = genre?.let { model.movies(it) } ?: model.library.moviesByRecent
            val series = genre?.let { model.series(it) } ?: model.library.seriesByRecent
            val channels = model.library.channels
            if (q.isEmpty()) Results(
                movies.asSequence().filter { model.isVisible(it.categoryId) }.take(120).toList(),
                series.asSequence().filter { model.isVisible(it.categoryId) }.take(120).toList(),
                channels.asSequence().filter { model.isVisible(it.categoryId) }.take(120).toList(),
            ) else Results(
                model.search(movies, q, { it.searchKey }, { model.isVisible(it.categoryId) }),
                model.search(series, q, { it.searchKey }, { model.isVisible(it.categoryId) }),
                model.search(channels, q, { it.searchKey }, { model.isVisible(it.categoryId) }),
            )
        }
    }

    val typed = query.isNotBlank()
    val count = when (scope) {
        Scope.MOVIES -> results.movies.size
        Scope.SERIES -> results.series.size
        Scope.CHANNELS -> results.channels.size
    }
    val heading = when {
        typed -> "Results for “${query.trim()}”"
        genre != null && scope != Scope.CHANNELS -> genre!!.label.lowercase().replaceFirstChar { it.uppercase() }
        scope == Scope.CHANNELS -> "All channels"
        else -> "Recently added"
    }

    LazyVerticalGrid(
        GridCells.Fixed(if (scope == Scope.CHANNELS) 5 else 7),
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Dims.gutter, end = Dims.gutter, top = Dims.contentTop + 6.dp, bottom = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "bar") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvTextField(
                    query, { query = it }, Modifier.weight(1f),
                    placeholder = scope.prompt, imeAction = ImeAction.Search, leading = Icons.Filled.Search,
                    height = 40.dp, shape = RoundedCornerShape(14.dp),
                )
                if (typed) CircleIconButton(Icons.Filled.Close, { query = "" }, size = 32.dp)
                HSpace(6.dp)
                for (s in Scope.entries) {
                    val n = when (s) {
                        Scope.MOVIES -> results.movies.size
                        Scope.SERIES -> results.series.size
                        Scope.CHANNELS -> results.channels.size
                    }
                    Chip(s.label, scope == s, { scope = s }, count = if (typed) n else null)
                }
            }
        }
        if (scope != Scope.CHANNELS) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "genres") {
                LazyRow(
                    Modifier.bleed(Dims.gutter),
                    contentPadding = PaddingValues(horizontal = Dims.gutter, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(Genre.entries, key = { it.name }) { g ->
                        GenreTile(g, genre == g) { genre = if (genre == g) null else g }
                    }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }, key = "heading") {
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Txt(heading, 19.sp, weight = FontWeight.Bold, color = C.dim, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                if (typed) Txt("$count match${if (count == 1) "" else "es"}", 11.sp, weight = FontWeight.SemiBold, color = C.faint,
                    modifier = Modifier.padding(bottom = 3.dp))
            }
        }
        if (count == 0) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                EmptyNote(Icons.Filled.Search, if (typed) "No matches for “${query.trim()}”." else "Nothing in this genre in your list.", Modifier.padding(top = 16.dp))
            }
        }
        when (scope) {
            Scope.MOVIES -> items(results.movies, key = { it.key }) { BrowsableCard(model, it, Modifier.fillMaxWidth()) }
            Scope.SERIES -> items(results.series, key = { it.key }) { BrowsableCard(model, it, Modifier.fillMaxWidth()) }
            Scope.CHANNELS -> items(results.channels, key = { "c${it.id}" }) { ch ->
                ChannelCard(model, ch, { model.play(ch, results.channels, "Search") }, Modifier.fillMaxWidth())
            }
        }
    }
}

/** Each genre in its own lettering. */
private class GenreStyle(val family: FontFamily, val weight: FontWeight, val size: Int, val italic: Boolean = false, val spacing: Float = 0f)

private fun style(g: Genre) = when (g) {
    Genre.ACTION -> GenreStyle(FontFamily.SansSerif, FontWeight.Black, 22, italic = true, spacing = 0.5f)
    Genre.DRAMA -> GenreStyle(FontFamily.Serif, FontWeight.Normal, 21, spacing = 4f)
    Genre.COMEDY -> GenreStyle(FontFamily.SansSerif, FontWeight.Black, 25, spacing = -1f)
    Genre.THRILLER -> GenreStyle(FontFamily.Serif, FontWeight.SemiBold, 24, italic = true)
    Genre.SCIFI -> GenreStyle(FontFamily.SansSerif, FontWeight.ExtraLight, 20, spacing = 5f)
    Genre.ROMANCE -> GenreStyle(FontFamily.Cursive, FontWeight.Bold, 26)
    Genre.HORROR -> GenreStyle(FontFamily.Serif, FontWeight.Black, 20, spacing = 3f)
    Genre.FAMILY -> GenreStyle(FontFamily.Cursive, FontWeight.Normal, 25)
    Genre.ANIMATION -> GenreStyle(FontFamily.SansSerif, FontWeight.ExtraBold, 20, italic = true)
    Genre.DOCUMENTARY -> GenreStyle(FontFamily.Monospace, FontWeight.SemiBold, 15)
}

@Composable
private fun GenreTile(genre: Genre, selected: Boolean, onClick: () -> Unit) {
    val s = style(genre)
    Focusable(
        onClick, Modifier.size(width = 150.dp, height = 70.dp), shape = RoundedCornerShape(18.dp), scale = 1.06f,
        color = if (selected) C.cream else C.panel, focusedColor = if (selected) Color.White else C.panelHi,
    ) {
        Box(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            Txt(genre.label, s.size.sp, weight = s.weight, family = s.family, italic = s.italic, spacing = s.spacing.sp,
                color = if (selected) C.ink else C.cream, maxLines = 1)
        }
    }
}
