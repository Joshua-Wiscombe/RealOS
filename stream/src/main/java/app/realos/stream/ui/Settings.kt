package app.realos.stream.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.realos.stream.AppModel
import app.realos.stream.data.Fmt

/** Two halves: the brand on the left, setting cards on the right. */
@Composable
fun SettingsPage(model: AppModel) {
    var categories by remember { mutableStateOf(false) }
    val categoriesReq = remember { FocusRequester() }
    val backReq = remember { FocusRequester() }
    var returning by remember { mutableStateOf(false) }
    BackHandler(enabled = categories) {
        categories = false
        returning = true
    }
    Row(Modifier.fillMaxSize()) {
        BrandPanel(model, Modifier.width(400.dp).fillMaxHeight())
        Box(Modifier.width(1.dp).fillMaxHeight().background(C.hairline))
        if (!categories) {
            LaunchedEffect(returning) {
                if (returning) {
                    returning = false
                    categoriesReq.focusSoon()
                }
            }
            SettingsCards(model, Modifier.weight(1f), categoriesReq) { categories = true }
        } else {
            LaunchedEffect(Unit) { backReq.focusSoon() }
            HiddenCategories(model, Modifier.weight(1f), backReq) {
                categories = false
                returning = true
            }
        }
    }
}

@Composable
private fun BrandPanel(model: AppModel, modifier: Modifier) {
    val ctx = LocalContext.current
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() }
    Column(modifier.padding(top = Dims.contentTop + 20.dp, start = 36.dp, end = 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Wordmark(10.sp)
        VSpace(10.dp)
        Txt("RealStream", 40.sp, weight = FontWeight.Bold, family = FontFamily.Serif, color = C.gold, maxLines = 1)
        // Only true inside RealOS; RealStream on its own runs on any Android TV or Fire TV.
        if (LocalLauncher.current != null) {
            VSpace(4.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt("YOUR TV", 10.sp, weight = FontWeight.Bold, spacing = 2.sp, color = C.dim)
                Box(Modifier.size(3.dp).background(C.gold, CircleShape))
                Txt("ON REALOS", 10.sp, weight = FontWeight.Bold, spacing = 2.sp, color = C.gold)
            }
        }
        VSpace(30.dp)
        Row(
            Modifier.fillMaxWidth().background(C.panel, RoundedCornerShape(16.dp)).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Avatar(model.activeProfile, 40.dp)
            Column(Modifier.weight(1f)) {
                Txt("WATCHING AS", 10.sp, weight = FontWeight.Bold, spacing = 1.2.sp, color = C.faint)
                Txt(model.activeProfile?.name ?: "Me", 15.sp, weight = FontWeight.Bold, maxLines = 1)
            }
            PillButton("Switch", { model.showProfiles = true }, kind = Pill.Secondary, height = 28.dp)
        }
        VSpace(14.dp)
        Txt("Hold OK on anything for more options.", 11.sp, color = C.faint)
        if (version != null) Txt("Version $version", 11.sp, color = C.faint, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun SettingsCards(model: AppModel, modifier: Modifier, categoriesReq: FocusRequester, openCategories: () -> Unit) {
    val options = LocalOptions.current
    val account = model.account
    val status = model.status
    val host = account?.server?.let { Uri.parse(it).host ?: it } ?: "—"
    val expiry = status?.expires?.let { ms ->
        val days = ((ms - System.currentTimeMillis()) / 86_400_000L).toInt()
        when {
            days < 0 -> "Expired"
            days == 0 -> "Expires today"
            else -> "Expires in ${Fmt.count(days, "day")}"
        }
    } ?: if (status != null) "No expiry date" else "Checking…"
    val updated = model.library.updated?.let { Fmt.ago(it) } ?: "Never"

    LazyColumn(
        modifier.fillMaxHeight(),
        contentPadding = PaddingValues(start = 24.dp, end = Dims.gutter, top = Dims.contentTop + 2.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Label("IPTV SETTINGS") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Card(Icons.Filled.Sensors, Modifier.weight(1f), onClick = {
                    options.show(host, Option("Sign out of this portal") { model.signOut() })
                }) {
                    Small("CURRENT PORTAL")
                    Txt(host, 14.sp, weight = FontWeight.Bold, maxLines = 1)
                    VSpace(6.dp)
                    Small("STATUS")
                    Badge(Icons.Filled.CalendarToday, expiry + if (status?.isTrial == true) " · Trial" else "")
                }
                Card(Icons.Filled.Refresh, Modifier.weight(1f), onClick = { model.refreshInBackground() },
                    action = if (model.isRefreshing) "Updating…" else "Refresh") {
                    Small("PLAYLIST UPDATED")
                    Txt(updated.replaceFirstChar { it.uppercase() }, 14.sp, weight = FontWeight.Bold, maxLines = 1)
                    VSpace(6.dp)
                    Small("CONNECTIONS")
                    Badge(Icons.Filled.People, status?.maxConnections?.let { "${status.activeConnections ?: 0} of $it in use" } ?: "—")
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Card(Icons.Filled.Category, Modifier.weight(1f), title = "Manage categories", onClick = openCategories, focusRequester = categoriesReq)
                Card(Icons.AutoMirrored.Filled.Logout, Modifier.weight(1f), title = "Sign out", onClick = {
                    options.show("Sign out of $host?", Option("Sign out") { model.signOut() }, Option("Cancel") {})
                })
            }
        }
        item { Label("PREFERENCES", Modifier.padding(top = 8.dp)) }
        item { ToggleRow("Autoplay next episode", "Starts the next episode when one ends", model.autoplayNext) { model.toggleAutoplayNext() } }
        item { ToggleRow("Hide adult categories", "Keeps adult channels and titles out of every list", model.hideAdult) { model.toggleHideAdult() } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Card(Icons.Filled.People, Modifier.weight(1f), title = "Profiles", onClick = { model.showProfiles = true })
                Card(Icons.Filled.Info, Modifier.weight(1f), title = "About", onClick = {
                    options.show("RealStream for RealOS", Option("Close") {})
                })
            }
        }
    }
}

@Composable
private fun HiddenCategories(model: AppModel, modifier: Modifier, backReq: FocusRequester, onBack: () -> Unit) {
    val hidden = model.hiddenCategories.entries.sortedBy { it.value.lowercase() }
    LazyColumn(
        modifier.fillMaxHeight(),
        contentPadding = PaddingValues(start = 24.dp, end = Dims.gutter, top = Dims.contentTop + 2.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircleIconButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, onBack, size = 32.dp, focusRequester = backReq)
                Column {
                    Small("SETTINGS")
                    Txt("Hidden Categories", 22.sp, weight = FontWeight.ExtraBold)
                }
            }
        }
        if (hidden.isEmpty()) {
            item { EmptyNote(Icons.Filled.VisibilityOff, "Nothing hidden. Hold OK on a category to hide it.", Modifier.padding(top = 10.dp)) }
        }
        items(hidden, key = { it.key }) { (id, name) ->
            Row(
                Modifier.fillMaxWidth().background(C.panel, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt(name, 13.sp, weight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                PillButton("Show", { model.unhideCategory(id) }, kind = Pill.Secondary, height = 28.dp)
            }
        }
    }
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) =
    Txt(text, 10.sp, modifier, weight = FontWeight.Black, spacing = 2.sp, color = C.gold)

@Composable
private fun Small(text: String) = Txt(text, 8.sp, weight = FontWeight.Black, spacing = 1.2.sp, color = C.gold.copy(alpha = 0.8f))

@Composable
private fun Badge(icon: ImageVector, text: String) {
    Row(
        Modifier.padding(top = 3.dp).background(Color.White.copy(alpha = 0.08f), CircleShape).padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Ico(icon, C.dim, 10.dp)
        Txt(text, 10.sp, weight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** A setting tile: icon top left, a chevron or gold action top right, then a title or custom lines. */
@Composable
private fun Card(
    icon: ImageVector,
    modifier: Modifier,
    title: String? = null,
    action: String? = null,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
    content: (@Composable () -> Unit)? = null,
) {
    Focusable(
        onClick, modifier.then(if (content == null) Modifier.height(78.dp) else Modifier), shape = RoundedCornerShape(16.dp), scale = 1.03f,
        color = C.panel, focusedColor = C.panelHi, focusRequester = focusRequester,
    ) { focused ->
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(26.dp).background(Color.White.copy(alpha = 0.07f), RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                    Ico(icon, C.gold, 14.dp)
                }
                Box(Modifier.weight(1f))
                if (action != null) {
                    Box(Modifier.background(if (focused) Color.White else C.gold, CircleShape).padding(horizontal = 12.dp, vertical = 4.dp)) {
                        Txt(action, 10.sp, weight = FontWeight.Bold, color = C.ink, maxLines = 1)
                    }
                } else {
                    Ico(Icons.AutoMirrored.Filled.KeyboardArrowRight, if (focused) Color.White else C.faint, 14.dp)
                }
            }
            if (content != null) {
                VSpace(10.dp)
                content()
            } else {
                Box(Modifier.weight(1f))
                Txt(title.orEmpty(), 13.sp, weight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}
