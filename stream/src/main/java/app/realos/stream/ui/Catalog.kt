@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package app.realos.stream.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Movie
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.realos.stream.AppModel
import app.realos.stream.Tab
import app.realos.stream.data.Browsable
import app.realos.stream.data.Category
import app.realos.stream.data.Fmt

private sealed interface Shelf {
    data object Favourites : Shelf
    data object Recent : Shelf
    data class Cat(val c: Category) : Shelf
}

private enum class SortOrder(val label: String) { RECENT("Recently added"), AZ("A–Z"), RATING("Top rated") }

@Composable
fun MoviesPage(model: AppModel) = CatalogPage(
    model, "Movies", Tab.MOVIES, model.movieCategories,
    count = { model.library.moviesByCategory[it.id]?.size ?: 0 },
    items = { s ->
        when (s) {
            Shelf.Favourites -> model.favouriteMovies
            Shelf.Recent -> model.recentMovies
            is Shelf.Cat -> model.movies(s.c.id)
        }
    },
)

@Composable
fun SeriesPage(model: AppModel) = CatalogPage(
    model, "Series", Tab.SERIES, model.seriesCategories,
    count = { model.library.seriesByCategory[it.id]?.size ?: 0 },
    items = { s ->
        when (s) {
            Shelf.Favourites -> model.favouriteSeries
            Shelf.Recent -> model.recentSeries
            is Shelf.Cat -> model.series(s.c.id)
        }
    },
)

/** Featured artwork, then category tiles. A tile opens that category as a poster grid. */
@Composable
private fun CatalogPage(
    model: AppModel,
    title: String,
    tab: Tab,
    categories: List<Category>,
    count: (Category) -> Int,
    items: (Shelf) -> List<Browsable>,
) {
    val options = LocalOptions.current
    var shelf by remember { mutableStateOf<Shelf?>(null) }
    var lastShelf by remember { mutableStateOf<Shelf?>(null) }
    var sort by remember { mutableStateOf(SortOrder.RECENT) }
    val browseState = rememberLazyGridState()
    val tileReq = remember { FocusRequester() }
    val firstReq = remember { FocusRequester() }
    val backReq = remember { FocusRequester() }
    var returning by remember { mutableStateOf(false) }
    var heroFocused by remember { mutableStateOf(false) }
    val featured = remember(model.library, model.hiddenCategories, model.hideAdult) { model.featured(tab) }

    fun open(s: Shelf) {
        sort = SortOrder.RECENT
        lastShelf = s
        shelf = s
    }

    BackHandler(enabled = shelf != null) {
        shelf = null
        returning = true
    }

    val current = shelf
    if (current == null) {
        LaunchedEffect(returning) {
            if (returning) {
                returning = false
                tileReq.focusSoon()
            }
        }
        HeroScroll({ heroFocused }) { rows ->
        LazyVerticalGrid(
            GridCells.Fixed(5),
            Modifier.fillMaxSize(),
            state = browseState,
            contentPadding = PaddingValues(start = Dims.gutter, end = Dims.gutter, bottom = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "hero") {
                if (featured.isEmpty()) {
                    Txt(title, 38.sp, weight = FontWeight.ExtraBold, modifier = Modifier.padding(top = Dims.contentTop + 8.dp, bottom = 8.dp))
                } else {
                    Column(Modifier.bleed(Dims.gutter)) {
                        NestedRows(rows) { FeaturedHero(model, featured, Modifier.onFocusChanged { heroFocused = it.hasFocus }) }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
            val tiles = listOf<Pair<Shelf, String>>(Shelf.Favourites to "Favourites", Shelf.Recent to "Recently added") +
                categories.map { Shelf.Cat(it) to it.name }
            items(tiles, key = { (s, _) -> if (s is Shelf.Cat) s.c.id else s.toString() }) { (s, name) ->
                CategoryTile(
                    name, { open(s) },
                    count = (s as? Shelf.Cat)?.let { count(it.c) },
                    favourite = s == Shelf.Favourites,
                    focusRequester = if (s == lastShelf) tileReq else null,
                    onLongClick = (s as? Shelf.Cat)?.let { cs ->
                        { options.show(cs.c.name, Option("Hide “${cs.c.name}”") { model.hideCategory(cs.c.id, cs.c.name) }) }
                    },
                )
            }
        }
        }
    } else {
        val list = remember(current, sort, model.library) {
            val raw = items(current)
            when (sort) {
                SortOrder.RECENT -> raw
                SortOrder.AZ -> raw.sortedBy { it.title.lowercase() }
                SortOrder.RATING -> raw.sortedByDescending { it.rating ?: 0.0 }
            }
        }
        LaunchedEffect(current) { if (list.isNotEmpty()) firstReq.focusSoon() else backReq.focusSoon() }
        LazyVerticalGrid(
            GridCells.Fixed(7),
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Dims.gutter, end = Dims.gutter, top = Dims.contentTop + 4.dp, bottom = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "header") {
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    CircleIconButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, {
                        shelf = null
                        returning = true
                    }, size = 36.dp, focusRequester = backReq)
                    Column(Modifier.weight(1f)) {
                        Txt(title.uppercase(), 10.sp, weight = FontWeight.Black, spacing = 2.5.sp, color = C.gold)
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Txt(shelfTitle(current), 28.sp, weight = FontWeight.ExtraBold, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                            Txt(Fmt.count(list.size, "title"), 11.sp, weight = FontWeight.SemiBold, color = C.faint, modifier = Modifier.padding(bottom = 5.dp))
                        }
                    }
                    if (current != Shelf.Favourites) {
                        for (o in SortOrder.entries) Chip(o.label, sort == o, { sort = o })
                    }
                }
            }
            if (list.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyNote(
                        if (current == Shelf.Favourites) Icons.Filled.AutoAwesome else Icons.Filled.Movie,
                        if (current == Shelf.Favourites) "Hold OK on any title and pick Add to Favourites to keep it here." else "Nothing here yet.",
                        Modifier.padding(top = 30.dp),
                    )
                }
            } else {
                itemsIndexed(list, key = { _, it -> it.key }) { i, item ->
                    BrowsableCard(model, item, Modifier.fillMaxWidth(), focusRequester = if (i == 0) firstReq else null)
                }
            }
        }
    }
}

private fun shelfTitle(s: Shelf) = when (s) {
    Shelf.Favourites -> "Favourites"
    Shelf.Recent -> "Recently added"
    is Shelf.Cat -> s.c.name
}

/** Lets a full-width item inside a padded grid reach the screen edges (the hero artwork). */
fun Modifier.bleed(x: Dp) = layout { measurable, constraints ->
    val extra = x.roundToPx() * 2
    val w = constraints.maxWidth + extra
    val p = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
    layout(constraints.maxWidth, p.height) { p.place(-extra / 2, 0) }
}
