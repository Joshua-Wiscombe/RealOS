@file:OptIn(ExperimentalComposeUiApi::class)

package app.realos.stream.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.realos.stream.AppModel
import app.realos.stream.Phase
import app.realos.stream.Tab
import app.realos.stream.data.Profile
import app.realos.stream.player.PlayerScreen
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun Root(model: AppModel) {
    Box(Modifier.fillMaxSize()) {
        AppBackground()
        // RealOS is a home screen first: its nav and apps are there before (and without) an IPTV login.
        if (LocalLauncher.current != null) Main(model)
        else Crossfade(model.phase, label = "phase") { phase ->
            when (phase) {
                Phase.Launching -> Box(Modifier.fillMaxSize())
                Phase.SignedOut -> SignIn(model)
                Phase.Loading -> Loading(model)
                is Phase.Failed -> Failure(model, phase.message)
                Phase.Ready -> Main(model)
            }
        }
    }
}

// MARK: Sign in, loading, failure

@Composable
private fun SignIn(model: AppModel) {
    val scope = rememberCoroutineScope()
    var server by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val serverReq = remember { FocusRequester() }
    val userReq = remember { FocusRequester() }
    val passReq = remember { FocusRequester() }
    val connectReq = remember { FocusRequester() }
    // In RealOS this is a page you can pass over on the nav, so it mustn't grab the remote.
    val launcher = LocalLauncher.current
    LaunchedEffect(Unit) { if (launcher == null) serverReq.focusSoon() }

    fun submit() {
        if (busy || server.isBlank()) return
        busy = true
        scope.launch {
            model.signIn(server, username, password)
            busy = false
        }
    }

    // An M3U link carries the login in its query: pasting one fills the other two boxes.
    fun autofill(text: String) {
        if (!text.contains("username=")) return
        val uri = runCatching { Uri.parse(text.trim()) }.getOrNull() ?: return
        if (username.isEmpty()) uri.getQueryParameter("username")?.let { username = it }
        if (password.isEmpty()) uri.getQueryParameter("password")?.let { password = it }
    }

    Box(Modifier.fillMaxSize().padding(top = if (launcher != null) Dims.contentTop - 10.dp else 0.dp).drawBehind {
        drawCircle(Brush.radialGradient(listOf(C.gold.copy(alpha = 0.18f), Color.Transparent), Offset(0f, 0f), size.width * 0.45f),
            size.width * 0.45f, Offset(0f, 0f))
        drawCircle(Brush.radialGradient(listOf(Color(0xFF8C2E33).copy(alpha = 0.22f), Color.Transparent), Offset(size.width, size.height), size.width * 0.5f),
            size.width * 0.5f, Offset(size.width, size.height))
    }, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Wordmark(10.sp)
            VSpace(8.dp)
            Row(verticalAlignment = Alignment.Bottom) {
                Txt("New ", 32.sp, weight = FontWeight.Bold)
                Txt("portal.", 32.sp, weight = FontWeight.Bold, italic = true, color = C.gold)
            }
            VSpace(14.dp)
            Column(
                Modifier.width(430.dp)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(22.dp))
                    .padding(horizontal = 26.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Txt("Enter the Xtream Codes details from your IPTV provider.", 12.sp, color = C.dim)
                Field("SERVER URL")
                TvTextField(server, { server = it; autofill(it) }, Modifier.fillMaxWidth(), placeholder = "http://provider.example:8080",
                    keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next, onSubmit = { userReq.tryFocus() }, height = 36.dp, fontSize = 13.sp,
                    focusRequester = serverReq)
                Field("USERNAME")
                TvTextField(username, { username = it }, Modifier.fillMaxWidth(), imeAction = ImeAction.Next,
                    onSubmit = { passReq.tryFocus() }, height = 36.dp, fontSize = 13.sp, focusRequester = userReq)
                Field("PASSWORD")
                TvTextField(password, { password = it }, Modifier.fillMaxWidth(), password = true, imeAction = ImeAction.Go,
                    onSubmit = { connectReq.tryFocus() }, height = 36.dp, fontSize = 13.sp, focusRequester = passReq)
                model.signInError?.let {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Ico(Icons.Filled.ErrorOutline, C.warn, 14.dp)
                        Txt(it, 11.sp, weight = FontWeight.Medium, color = C.warn, maxLines = 2)
                    }
                }
                PillButton(if (busy) "Connecting…" else "Connect", ::submit, Modifier.fillMaxWidth().padding(top = 4.dp),
                    kind = Pill.Gold, height = 38.dp, enabled = !busy && server.isNotBlank(), focusRequester = connectReq)
                Txt("Got an M3U link? Put the whole link in Server URL and the rest fills in. Your details stay on this TV.",
                    10.sp, color = C.faint, lineHeight = 13.sp)
            }
        }
    }
}

@Composable
private fun Field(text: String) = Txt(text, 10.sp, weight = FontWeight.Bold, spacing = 1.sp, color = C.faint, modifier = Modifier.padding(top = 2.dp))

@Composable
private fun Loading(model: AppModel) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Wordmark(11.sp)
        VSpace(18.dp)
        Spinner(Modifier.size(34.dp))
        VSpace(18.dp)
        Txt("Getting your library ready", 26.sp, weight = FontWeight.Bold)
        VSpace(8.dp)
        Txt(model.loadingStep.ifEmpty { "Loading…" }, 13.sp, weight = FontWeight.Medium, color = C.dim)
        VSpace(6.dp)
        Txt("Big libraries take a moment the first time. After that it opens straight away.", 11.sp, color = C.faint)
    }
}

@Composable
private fun Failure(model: AppModel, message: String) {
    val retryReq = remember { FocusRequester() }
    val launcher = LocalLauncher.current
    LaunchedEffect(Unit) { if (launcher == null) retryReq.focusSoon() }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Ico(Icons.Filled.WifiOff, C.gold, 34.dp)
        VSpace(14.dp)
        Txt("Couldn't load your library", 24.sp, weight = FontWeight.Bold)
        VSpace(8.dp)
        Txt(message, 13.sp, color = C.dim, maxLines = 4, modifier = Modifier.width(460.dp), align = androidx.compose.ui.text.style.TextAlign.Center)
        VSpace(18.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton("Try again", { model.retry() }, focusRequester = retryReq)
            PillButton("Sign out", { model.signOut() }, kind = Pill.Secondary)
        }
    }
}

// MARK: Main

private val navTabs = listOf(
    Tab.SEARCH to Icons.Outlined.Search,
    Tab.HOME to Icons.Outlined.Home,
    Tab.APPS to Icons.Outlined.Apps,
    Tab.LIVE to Icons.Outlined.LiveTv,
    Tab.SPORTS to Icons.Outlined.SportsSoccer,
    Tab.MOVIES to Icons.Outlined.Movie,
    Tab.SERIES to Icons.Outlined.VideoLibrary,
    Tab.SETTINGS to Icons.Outlined.Settings,
)

@Composable
private fun Main(model: AppModel) {
    val options = remember { OptionsState() }
    val pageMemory = remember { FocusMemory() }
    val detailMemory = remember { FocusMemory() }
    val profileMemory = remember { FocusMemory() }
    val playerMemory = remember { FocusMemory() }
    val navReqs = remember { Tab.entries.associateWith { FocusRequester() } }
    var hasFocus by remember { mutableStateOf(false) }
    var navFocused by remember { mutableStateOf(false) }
    val player = model.player
    val vodOpen = player != null && !player.isLive
    val liveFull = model.tab == Tab.LIVE && model.liveFullscreen

    // Back walks out: page → its nav icon → Home → leave the app.
    BackHandler(enabled = !(navFocused && model.tab == Tab.HOME)) {
        if (!navFocused) navReqs[model.tab]?.tryFocus()
        else {
            model.go(Tab.HOME)
            navReqs[Tab.HOME]?.tryFocus()
        }
    }

    fun restore() {
        when {
            options.current != null -> {} // the menu focuses its first option
            vodOpenNow(model) -> playerMemory.restore()
            model.showProfiles -> profileMemory.restore()
            model.detail != null -> detailMemory.restore()
            model.tab == Tab.LIVE && model.liveFullscreen -> {}
            // The remembered card can be gone (its row changed); then the page's first item, then the nav.
            else -> if (pageMemory.last?.tryFocus() != true && !pageMemory.root.tryFocus()) navReqs[model.tab]?.tryFocus()
        }
    }

    // When a layer closes, Compose hands focus to the first thing it finds (usually the nav). Put it back on
    // whatever had it before the layer opened.
    val top = when {
        options.current != null -> 4
        model.showProfiles -> 3
        vodOpen -> 2
        model.detail != null -> 1
        else -> 0
    }
    var lastTop by remember { mutableIntStateOf(0) }
    LaunchedEffect(top) {
        val closed = top < lastTop
        lastTop = top
        if (closed) {
            withFrameNanosOnce()
            restore()
        }
    }
    LaunchedEffect(model.tab) {
        if (model.enterPage) {
            model.enterPage = false
            withFrameNanosOnce()
            withFrameNanosOnce()
            pageMemory.root.tryFocus()
        }
    }
    // And if focus is lost some other way (a focused button disappears, a row reloads), or slips under the top
    // layer, recover.
    LaunchedEffect(Unit) {
        withFrameNanosOnce()
        pageMemory.root.tryFocus()
        while (true) {
            delay(150)
            val layer = when {
                options.current != null -> null
                model.showProfiles -> profileMemory
                vodOpenNow(model) -> playerMemory
                model.detail != null -> detailMemory
                else -> null
            }
            if (!hasFocus || (layer != null && !layer.hasFocus)) restore()
        }
    }

    CompositionLocalProvider(LocalOptions provides options) {
        Box(Modifier.fillMaxSize().onFocusChanged { hasFocus = it.hasFocus }) {
            Layer(pageMemory, trap = false) {
                when (model.tab) {
                    Tab.SEARCH -> Iptv(model) { SearchPage(model) }
                    Tab.HOME -> HomePage(model)
                    Tab.APPS -> LocalLauncher.current?.apps?.invoke(model)
                    Tab.LIVE -> Iptv(model) { LiveTvPage(model) }
                    Tab.SPORTS -> Iptv(model) { SportsPage(model) }
                    Tab.MOVIES -> Iptv(model) { MoviesPage(model) }
                    Tab.SERIES -> Iptv(model) { SeriesPage(model) }
                    Tab.SETTINGS -> Iptv(model) { SettingsPage(model) }
                }
            }
            // RealOS's bar is see-through glass: fade the page out behind it so rows scrolling under stay quiet.
            if (LocalLauncher.current != null && !liveFull) Box(
                Modifier.fillMaxWidth().height(112.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)))
            )
            AnimatedVisibility(!liveFull, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
                // Down from the nav goes back to where you were on the page (the page is one big block to the
                // focus search, which isn't "below" the nav, so it has to be explicit).
                NavPill(model, navReqs, onDown = { if (pageMemory.last?.tryFocus() != true) pageMemory.root.tryFocus() }) { navFocused = it }
            }
            LocalLauncher.current?.let { launcher ->
                if (!liveFull && !vodOpen && model.tab != Tab.HOME) Box(Modifier.align(Alignment.TopEnd).padding(top = 18.dp, end = Dims.gutter)) { launcher.corner() }
            }
            model.detail?.let { DetailOverlay(model, it, detailMemory) }
            if (model.showProfiles) ProfilePicker(model, profileMemory)
            if (vodOpen) PlayerScreen(model, player!!, playerMemory)
            OptionsDialog(options)
        }
    }
}

private fun vodOpenNow(model: AppModel) = model.player?.isLive == false

/** In RealOS the IPTV pages exist before IPTV does: until the library is ready they show sign-in, loading or the error. */
@Composable
private fun Iptv(model: AppModel, page: @Composable () -> Unit) {
    when (val phase = model.phase) {
        Phase.Ready -> page()
        Phase.SignedOut -> SignIn(model)
        is Phase.Failed -> Failure(model, phase.message)
        else -> Loading(model)
    }
}

private suspend fun withFrameNanosOnce() = androidx.compose.runtime.withFrameNanos { }

/** The floating icon bar. Resting on an icon for a moment opens that page. */
@Composable
private fun NavPill(model: AppModel, reqs: Map<Tab, FocusRequester>, onDown: () -> Unit, onFocused: (Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Job?>(null) }
    var focusedTab by remember { mutableStateOf<Tab?>(null) }
    var avatarFocused by remember { mutableStateOf(false) }
    val launcher = LocalLauncher.current
    val tabs = if (launcher != null) navTabs else navTabs.filter { it.first != Tab.APPS }
    Column(Modifier.padding(top = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier
                .then(
                    if (launcher != null) Modifier.glass(CircleShape)
                    else Modifier.background(Color(0xE6141416), CircleShape).border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape)
                )
                .padding(horizontal = 5.dp, vertical = 4.dp)
                .focusProperties { enter = { reqs[model.tab] ?: FocusRequester.Default } }
                .onPreviewKeyEvent { e ->
                    when {
                        e.type != KeyEventType.KeyDown -> false
                        e.key == Key.DirectionDown -> { onDown(); true }
                        e.key == Key.DirectionUp -> true
                        else -> false
                    }
                }
                .onFocusChanged {
                    onFocused(it.hasFocus)
                    if (!it.hasFocus) {
                        pending?.cancel()
                        focusedTab = null
                        avatarFocused = false
                    }
                }
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Focusable(
                { model.showProfiles = true }, Modifier.size(30.dp).focusProperties { left = FocusRequester.Cancel }, shape = CircleShape, scale = 1.12f, borderWidth = 1.5.dp,
                onFocus = { pending?.cancel(); focusedTab = null; avatarFocused = true },
            ) {
                Avatar(model.activeProfile, 30.dp, round = true)
            }
            Divider()
            for ((t, icon) in tabs) {
                if (t == Tab.SETTINGS) Divider()
                NavIcon(icon, model.tab == t, reqs.getValue(t), last = t == tabs.last().first, label = if (launcher != null) t.title else null, onFocus = {
                    focusedTab = t
                    avatarFocused = false
                    pending?.cancel()
                    if (model.tab != t) pending = scope.launch {
                        delay(260)
                        model.go(t)
                    }
                }) {
                    pending?.cancel()
                    model.go(t)
                }
            }
        }
        // Icons alone are hard to read from the couch, so the focused one is named underneath (RealOS labels them all).
        val label = focusedTab?.title ?: if (avatarFocused) "Profiles" else null
        if (launcher == null) Box(Modifier.height(20.dp).padding(top = 5.dp)) {
            if (label != null) Txt(label, 10.sp, weight = FontWeight.Bold, spacing = 0.6.sp, color = C.cream, maxLines = 1)
        }
    }
}

@Composable
private fun Divider() = Box(Modifier.padding(horizontal = 5.dp).size(1.dp, 18.dp).background(Color.White.copy(alpha = 0.15f)))

@Composable
private fun NavIcon(icon: ImageVector, selected: Boolean, req: FocusRequester, last: Boolean, label: String?, onFocus: () -> Unit, onClick: () -> Unit) {
    if (label != null) return LabelledNavIcon(icon, label, selected, req, last, onFocus, onClick)
    Focusable(
        onClick, Modifier.size(width = 40.dp, height = 30.dp).then(if (last) Modifier.focusProperties { right = FocusRequester.Cancel } else Modifier), shape = CircleShape, scale = 1.1f, border = null, focusRequester = req, onFocus = onFocus,
        color = if (selected) Color.White.copy(alpha = 0.16f) else Color.Transparent, focusedColor = Color.White,
    ) { focused ->
        Ico(icon, if (focused) C.ink else if (selected) Color.White else Color.White.copy(alpha = 0.7f), 17.dp, Modifier.align(Alignment.Center))
    }
}

/** RealOS's nav item: icon over its name, the current page lit in gold glass. */
@Composable
private fun LabelledNavIcon(icon: ImageVector, label: String, selected: Boolean, req: FocusRequester, last: Boolean, onFocus: () -> Unit, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Focusable(
        onClick, Modifier.size(width = 62.dp, height = 46.dp).then(if (last) Modifier.focusProperties { right = FocusRequester.Cancel } else Modifier),
        shape = shape, scale = 1.08f, border = null, focusRequester = req, onFocus = onFocus,
        color = if (selected) C.gold.copy(alpha = 0.22f) else Color.Transparent, focusedColor = Color.White,
    ) { focused ->
        if (selected && !focused) Box(Modifier.fillMaxSize().border(1.dp, C.gold.copy(alpha = 0.55f), shape))
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            val tint = if (focused) C.ink else if (selected) C.cream else Color.White.copy(alpha = 0.78f)
            Ico(icon, tint, 17.dp)
            Txt(label, 10.sp, weight = if (selected || focused) FontWeight.Bold else FontWeight.Medium, color = tint, maxLines = 1)
        }
    }
}

// MARK: Profiles

@Composable
private fun ProfilePicker(model: AppModel, memory: FocusMemory) {
    val options = LocalOptions.current
    var editing by remember { mutableStateOf<Profile?>(null) }
    var adding by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    val activeReq = remember { FocusRequester() }
    val addReq = remember { FocusRequester() }
    val naming = adding || editing != null

    fun finish() {
        val e = editing
        if (e != null) model.renameProfile(e, name) else if (adding) model.addProfile(name)
        editing = null
        adding = false
    }

    BackHandler {
        if (naming) {
            editing = null
            adding = false
        } else model.showProfiles = false
    }
    LaunchedEffect(naming) { if (!naming) activeReq.focusSoon() }

    Layer(memory, trap = true, Modifier.background(C.bg.copy(alpha = 0.97f))) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Wordmark(10.sp)
            VSpace(8.dp)
            Row(verticalAlignment = Alignment.Bottom) {
                Txt(if (naming) (if (adding) "New " else "Rename ") else "Who's ", 30.sp, weight = FontWeight.Bold)
                Txt(if (naming) "profile." else "watching?", 30.sp, weight = FontWeight.Bold, italic = true, color = C.gold)
            }
            VSpace(24.dp)
            if (naming) {
                Avatar(editing ?: Profile("new", name.ifEmpty { "?" }, model.profiles.size), 84.dp)
                VSpace(16.dp)
                TvTextField(name, { name = it.take(20) }, Modifier.width(260.dp), placeholder = "Name", onSubmit = ::finish, autoEdit = true)
                VSpace(12.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton("Save", ::finish, enabled = name.isNotBlank())
                    PillButton("Cancel", { editing = null; adding = false }, kind = Pill.Secondary)
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(26.dp), verticalAlignment = Alignment.Top) {
                    for (p in model.profiles) {
                        val active = p.id == model.activeProfileId
                        ProfileTile(p, active, if (active) activeReq else null,
                            onClick = { model.selectProfile(p) },
                            onLongClick = {
                                val choices = buildList {
                                    add(Option("Rename") { name = p.name; editing = p })
                                    if (model.profiles.size > 1) add(Option("Delete") { model.deleteProfile(p) })
                                }
                                options.show(p.name, *choices.toTypedArray())
                            })
                    }
                    if (model.profiles.size < 6) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Focusable({ name = ""; adding = true }, Modifier.size(84.dp), shape = RoundedCornerShape(23.dp), scale = 1.08f,
                                color = Color.White.copy(alpha = 0.06f), focusedColor = Color.White.copy(alpha = 0.16f), focusRequester = addReq) {
                                Ico(Icons.Filled.Add, Color.White, 30.dp, Modifier.align(Alignment.Center))
                            }
                            VSpace(10.dp)
                            Txt("Add", 13.sp, weight = FontWeight.SemiBold, color = C.dim)
                        }
                    }
                }
                VSpace(22.dp)
                Txt("Hold OK on a profile to rename or delete it.", 11.sp, color = C.faint)
            }
        }
    }
}

@Composable
private fun ProfileTile(p: Profile, active: Boolean, req: FocusRequester?, onClick: () -> Unit, onLongClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Focusable(onClick, Modifier.size(84.dp), onLongClick = onLongClick, shape = RoundedCornerShape(23.dp), scale = 1.1f,
            border = C.gold, borderWidth = 2.5.dp, focusRequester = req) {
            Avatar(p, 84.dp)
        }
        VSpace(10.dp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            if (active) Box(Modifier.size(5.dp).background(C.gold, CircleShape))
            Txt(p.name, 13.sp, weight = FontWeight.SemiBold, color = if (active) C.cream else C.dim, maxLines = 1)
        }
    }
}
