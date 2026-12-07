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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.realos.stream.AppModel
import app.realos.stream.data.Fmt

/** Two panes, like the TV's own settings: who's watching on the left, the list of settings on the right. */
@Composable
fun SettingsPage(model: AppModel) {
    var categories by remember { mutableStateOf(false) }
    val categoriesReq = remember { FocusRequester() }
    val firstReq = remember { FocusRequester() }
    var returning by remember { mutableStateOf(false) }
    BackHandler(enabled = categories) {
        categories = false
        returning = true
    }
    Row(Modifier.fillMaxSize()) {
        ProfilePane(model, Modifier.width(330.dp).fillMaxHeight())
        if (!categories) {
            LaunchedEffect(returning) {
                if (returning) {
                    returning = false
                    categoriesReq.focusSoon()
                }
            }
            SettingsList(model, Modifier.weight(1f), categoriesReq) { categories = true }
        } else {
            LaunchedEffect(Unit) { firstReq.focusSoon() }
            HiddenCategories(model, Modifier.weight(1f), firstReq) {
                categories = false
                returning = true
            }
        }
    }
}

@Composable
private fun ProfilePane(model: AppModel, modifier: Modifier) {
    Column(modifier.padding(top = Dims.contentTop + 6.dp, start = Dims.gutter, end = 28.dp)) {
        Txt("Settings", 34.sp, weight = FontWeight.Bold, family = Display)
        VSpace(18.dp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Avatar(model.activeProfile, 44.dp)
            Column(Modifier.weight(1f)) {
                Txt("Watching as", 12.sp, color = C.faint)
                Txt(model.activeProfile?.name ?: "Me", 16.sp, weight = FontWeight.Bold, maxLines = 1)
            }
            PillButton("Switch", { model.showProfiles = true }, kind = Pill.Secondary, height = 30.dp)
        }
        VSpace(16.dp)
        Txt("Hold OK on anything for more options.", 12.sp, color = C.faint)
    }
}

@Composable
private fun SettingsList(model: AppModel, modifier: Modifier, categoriesReq: FocusRequester, openCategories: () -> Unit) {
    val options = LocalOptions.current
    val ctx = LocalContext.current
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() }
    val status = model.status
    val host = model.account?.server?.let { Uri.parse(it).host ?: it } ?: "—"
    val expiry = status?.expires?.let { ms ->
        val days = ((ms - System.currentTimeMillis()) / 86_400_000L).toInt()
        when {
            days < 0 -> "Expired"
            days == 0 -> "Expires today"
            else -> "Expires in ${Fmt.count(days, "day")}"
        }
    } ?: if (status != null) "No expiry date" else "Checking…"
    val portal = listOfNotNull(
        expiry,
        "Trial".takeIf { status?.isTrial == true },
        status?.maxConnections?.let { "${status.activeConnections ?: 0} of $it connections in use" },
    ).joinToString(" · ")
    val updated = model.library.updated?.let { "Updated ${Fmt.ago(it)}" } ?: "Never updated"
    val hidden = model.hiddenCategories.size

    LazyColumn(
        modifier.fillMaxHeight(),
        contentPadding = PaddingValues(end = Dims.gutter, top = Dims.contentTop, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Group("Your provider") }
        item {
            SettingRow(Icons.Filled.Sensors, host, portal) {
                options.show(host, Option("Sign out of this portal") { model.signOut() })
            }
        }
        item {
            SettingRow(Icons.Filled.Refresh, "Playlist", updated, action = if (model.isRefreshing) "Updating…" else "Refresh") {
                model.refreshInBackground()
            }
        }
        item {
            SettingRow(Icons.Filled.Category, "Manage categories", if (hidden > 0) "$hidden hidden" else "Nothing hidden",
                focusRequester = categoriesReq, onClick = openCategories)
        }
        item {
            SettingRow(Icons.AutoMirrored.Filled.Logout, "Sign out", null) {
                options.show("Sign out of $host?", Option("Sign out") { model.signOut() }, Option("Cancel") {})
            }
        }
        item { Group("Playback") }
        item { ToggleRow("Autoplay next episode", "Starts the next episode when one ends", model.autoplayNext) { model.toggleAutoplayNext() } }
        item { ToggleRow("Hide adult categories", "Keeps adult channels and titles out of every list", model.hideAdult) { model.toggleHideAdult() } }
        item { Group("RealStream") }
        item { SettingRow(Icons.Filled.People, "Profiles", Fmt.count(model.profiles.size, "profile")) { model.showProfiles = true } }
        item {
            SettingRow(Icons.Filled.Info, "About", version?.let { "Version $it" }) {
                options.show(listOfNotNull("RealStream", version).joinToString(" "), Option("Close") {})
            }
        }
    }
}

@Composable
private fun HiddenCategories(model: AppModel, modifier: Modifier, firstReq: FocusRequester, onBack: () -> Unit) {
    val hidden = model.hiddenCategories.entries.sortedBy { it.value.lowercase() }
    LazyColumn(
        modifier.fillMaxHeight(),
        contentPadding = PaddingValues(end = Dims.gutter, top = Dims.contentTop + 6.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Txt("Hidden categories", 34.sp, weight = FontWeight.Bold, family = Display, modifier = Modifier.padding(bottom = 6.dp)) }
        if (hidden.isEmpty()) {
            item { EmptyNote(Icons.Filled.VisibilityOff, "Nothing hidden. Hold OK on a category to hide it.", Modifier.padding(top = 10.dp)) }
        }
        itemsIndexed(hidden, key = { _, it -> it.key }) { i, (id, name) ->
            Row(
                Modifier.fillMaxWidth().background(C.panel, Corner.card).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt(name, 14.sp, weight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                PillButton("Show", { model.unhideCategory(id) }, kind = Pill.Secondary, height = 30.dp, focusRequester = if (i == 0) firstReq else null)
            }
        }
    }
}

@Composable
private fun Group(title: String) =
    Txt(title, 20.sp, weight = FontWeight.SemiBold, family = Display, color = C.cream, modifier = Modifier.padding(top = 12.dp, start = 2.dp))

/** One setting: a plain icon, its name and current value, then a chevron or a gold action. */
@Composable
private fun SettingRow(
    icon: ImageVector,
    title: String,
    detail: String?,
    action: String? = null,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    Focusable(
        onClick, Modifier.fillMaxWidth().height(56.dp), shape = Corner.card, scale = 1.02f,
        color = C.panel, focusedColor = C.panelHi, focusRequester = focusRequester,
    ) { focused ->
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Ico(icon, if (focused) C.cream else C.dim, 18.dp)
            HSpace(14.dp)
            Column(Modifier.weight(1f)) {
                Txt(title, 14.sp, weight = FontWeight.SemiBold, maxLines = 1)
                if (detail != null) Txt(detail, 12.sp, color = C.faint, maxLines = 1)
            }
            if (action != null) {
                Box(Modifier.background(if (focused) Color.White else C.gold, CircleShape).padding(horizontal = 12.dp, vertical = 4.dp)) {
                    Txt(action, 12.sp, weight = FontWeight.Bold, color = C.ink, maxLines = 1)
                }
            } else {
                Ico(Icons.AutoMirrored.Filled.KeyboardArrowRight, if (focused) Color.White else C.faint, 16.dp)
            }
        }
    }
}
