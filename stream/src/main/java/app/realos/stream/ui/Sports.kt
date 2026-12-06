package app.realos.stream.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.SportsBaseball
import androidx.compose.material.icons.filled.SportsBasketball
import androidx.compose.material.icons.filled.SportsCricket
import androidx.compose.material.icons.filled.SportsFootball
import androidx.compose.material.icons.filled.SportsGolf
import androidx.compose.material.icons.filled.SportsHockey
import androidx.compose.material.icons.filled.SportsMma
import androidx.compose.material.icons.filled.SportsMotorsports
import androidx.compose.material.icons.filled.SportsRugby
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.SportsTennis
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.realos.stream.AppModel
import app.realos.stream.data.Fmt
import app.realos.stream.data.Sport

private fun Sport.icon() = when (this) {
    Sport.ALL -> Icons.Filled.EmojiEvents
    Sport.FOOTBALL -> Icons.Filled.SportsSoccer
    Sport.BASKETBALL -> Icons.Filled.SportsBasketball
    Sport.AMERICAN_FOOTBALL -> Icons.Filled.SportsFootball
    Sport.AUSSIE_RULES, Sport.RUGBY -> Icons.Filled.SportsRugby
    Sport.CRICKET -> Icons.Filled.SportsCricket
    Sport.TENNIS -> Icons.Filled.SportsTennis
    Sport.FIGHTING -> Icons.Filled.SportsMma
    Sport.MOTORSPORT -> Icons.Filled.SportsMotorsports
    Sport.BASEBALL -> Icons.Filled.SportsBaseball
    Sport.HOCKEY -> Icons.Filled.SportsHockey
    Sport.GOLF -> Icons.Filled.SportsGolf
}

/** Sports Hub: a tile per sport your channels cover; a tile opens that sport's channels. */
@Composable
fun SportsPage(model: AppModel) {
    var open by rememberSaveable { mutableStateOf<Sport?>(null) }
    var last by rememberSaveable { mutableStateOf<Sport?>(null) }
    var returning by remember { mutableStateOf(false) }
    val tileReq = remember { FocusRequester() }
    val firstReq = remember { FocusRequester() }
    val sports = remember(model.library, model.hiddenCategories, model.hideAdult) { model.availableSports }

    BackHandler(enabled = open != null) {
        open = null
        returning = true
    }

    val sport = open
    if (sport == null) {
        LaunchedEffect(returning) {
            if (returning) {
                returning = false
                tileReq.focusSoon()
            }
        }
        LazyVerticalGrid(
            GridCells.Fixed(4),
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Dims.gutter, end = Dims.gutter, top = Dims.contentTop + 6.dp, bottom = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "title") {
                Column(Modifier.padding(bottom = 4.dp)) {
                    Txt("SPORTS", 10.sp, weight = FontWeight.Black, spacing = 2.5.sp, color = C.gold)
                    Txt("Sports Hub", 28.sp, weight = FontWeight.ExtraBold)
                }
            }
            if (sports.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                    EmptyNote(Icons.Filled.EmojiEvents, "None of your channels look like sports channels.", Modifier.padding(top = 20.dp))
                }
            }
            items(sports, key = { it.first.name }) { (s, n) ->
                SportTile(s, n, if (s == last) tileReq else null) {
                    last = s
                    open = s
                }
            }
        }
    } else {
        val channels = remember(sport, model.library, model.hiddenCategories, model.hideAdult) { model.channels(sport) }
        LaunchedEffect(sport) { firstReq.focusSoon() }
        LazyVerticalGrid(
            GridCells.Fixed(5),
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Dims.gutter, end = Dims.gutter, top = Dims.contentTop + 4.dp, bottom = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "header") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    CircleIconButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, {
                        open = null
                        returning = true
                    }, size = 36.dp, focusRequester = if (channels.isEmpty()) firstReq else null)
                    Ico(sport.icon(), Color(sport.glow), 26.dp)
                    Column {
                        Txt("SPORTS HUB", 10.sp, weight = FontWeight.Black, spacing = 2.5.sp, color = C.gold)
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Txt(sport.title, 28.sp, weight = FontWeight.ExtraBold, maxLines = 1)
                            Txt(Fmt.count(channels.size, "channel"), 11.sp, weight = FontWeight.SemiBold, color = C.faint, modifier = Modifier.padding(bottom = 5.dp))
                        }
                    }
                }
            }
            itemsIndexed(channels, key = { _, c -> c.id }) { i, ch ->
                ChannelCard(model, ch, { model.play(ch, channels, sport.title) }, Modifier.fillMaxWidth(),
                    focusRequester = if (i == 0) firstReq else null)
            }
        }
    }
}

@Composable
private fun SportTile(sport: Sport, count: Int, focusRequester: FocusRequester?, onClick: () -> Unit) {
    val glow = Color(sport.glow)
    Focusable(
        onClick, Modifier.fillMaxWidth().height(118.dp), shape = RoundedCornerShape(18.dp), scale = 1.05f, focusRequester = focusRequester,
    ) {
        Box(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(sport.top), Color(sport.bottom))))
                .drawBehind {
                    drawRect(Brush.radialGradient(listOf(glow.copy(alpha = 0.35f), Color.Transparent),
                        center = Offset(size.width * 0.78f, size.height * 0.4f), radius = size.height * 0.9f))
                }
        )
        Ico(sport.icon(), glow.copy(alpha = 0.9f), 62.dp, Modifier.align(Alignment.CenterEnd).offset(x = (-16).dp, y = (-8).dp))
        Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
            Txt(sport.title, 17.sp, weight = FontWeight.ExtraBold, maxLines = 1)
            Txt(Fmt.count(count, "channel"), 10.sp, weight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.7f), maxLines = 1)
        }
        Box(Modifier.align(Alignment.TopStart).padding(12.dp).size(6.dp).background(glow, RoundedCornerShape(50)))
    }
}
