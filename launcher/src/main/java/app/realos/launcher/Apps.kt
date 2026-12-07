package app.realos.launcher

import android.app.Application
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.realos.stream.ui.Corner
import app.realos.stream.ui.C
import app.realos.stream.ui.Dims
import app.realos.stream.ui.Focusable
import app.realos.stream.ui.LocalOptions
import app.realos.stream.ui.Option
import app.realos.stream.ui.SectionHeading
import app.realos.stream.ui.Txt
import app.realos.stream.ui.VSpace
import app.realos.stream.ui.glass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** An app the TV can open. [art] is its 16:9 TV banner when it has one, otherwise its icon ([isBanner] false). */
class TvApp(val pkg: String, val label: String, val component: ComponentName, val art: ImageBitmap?, val isBanner: Boolean, val icon: ImageBitmap?, val stamp: Long)

class AppsModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("apps", Context.MODE_PRIVATE)

    /** Every app, A to Z. */
    var all by mutableStateOf<List<TvApp>>(emptyList()); private set
    /** Apps moved to the front of the home row, in order. */
    var pinned by mutableStateOf(prefs.getString("pinned", "").orEmpty().split(',').filter { it.isNotEmpty() }); private set
    /** False until RealOS is the TV's home app: Home then shows a card offering to switch. */
    var isHome by mutableStateOf(true); private set

    private val cache = HashMap<String, TvApp>()

    /** The home row: pinned apps first, then the most recently opened, then the rest. */
    val homeRow: List<TvApp>
        get() {
            val byPkg = all.associateBy { it.pkg }
            val front = pinned.mapNotNull { byPkg[it] }
            val rest = all.filter { it.pkg !in pinned }.sortedByDescending { prefs.getLong("used:" + it.pkg, 0L) }
            return (front + rest).take(HOME_ROW)
        }

    fun reload() {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            all = withContext(Dispatchers.IO) { load(ctx) }
        }
    }

    private fun load(ctx: Context): List<TvApp> {
        val pm = ctx.packageManager
        // TV apps first; phone-style apps only when they have no TV entry, so sideloaded apps still show up.
        val found = LinkedHashMap<String, ResolveInfo>()
        for (cat in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            for (ri in pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(cat), 0)) {
                val pkg = ri.activityInfo.packageName
                if (pkg != ctx.packageName && pkg !in found) found[pkg] = ri
            }
        }
        return found.values.map { ri ->
            val ai = ri.activityInfo
            val stamp = runCatching { pm.getPackageInfo(ai.packageName, 0).lastUpdateTime }.getOrDefault(0L)
            cache[ai.packageName]?.takeIf { it.stamp == stamp } ?: run {
                val banner = ai.loadBanner(pm) ?: ai.applicationInfo.loadBanner(pm)
                val icon = ri.loadIcon(pm)?.let { bitmap(it, false) }
                val art = banner?.let { bitmap(it, true) } ?: icon
                TvApp(ai.packageName, ri.loadLabel(pm).toString(), ComponentName(ai.packageName, ai.name), art, banner != null, icon, stamp)
                    .also { cache[ai.packageName] = it }
            }
        }.sortedBy { it.label.lowercase() }
    }

    private fun bitmap(d: Drawable, banner: Boolean): ImageBitmap? = runCatching {
        val w = if (banner) 320 else 192
        val h = if (banner) 180 else 192
        d.toBitmap(w, h).asImageBitmap()
    }.getOrNull()

    fun open(ctx: Context, app: TvApp) {
        prefs.edit().putLong("used:" + app.pkg, System.currentTimeMillis()).apply()
        val pm = ctx.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(app.pkg)
            ?: pm.getLaunchIntentForPackage(app.pkg)
            ?: Intent(Intent.ACTION_MAIN).setComponent(app.component)
        runCatching { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun pin(pkg: String, front: Boolean) {
        pinned = if (front) listOf(pkg) + (pinned - pkg) else pinned - pkg
        prefs.edit().putString("pinned", pinned.joinToString(",")).apply()
    }

    fun checkHomeRole() {
        val ctx = getApplication<Application>()
        isHome = if (Build.VERSION.SDK_INT >= 29) {
            ctx.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) ?: true
        } else {
            ctx.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
                ?.activityInfo?.packageName == ctx.packageName
        }
    }

    companion object {
        const val HOME_ROW = 12
    }
}

/**
 * Asks Android to make RealOS the home app. Android shows its own dialog; the TV's owner decides. The role
 * request only works started for a result from an activity (Android checks who's asking), not as a plain start.
 */
fun requestHome(ctx: Context) {
    val activity = ctx as? android.app.Activity ?: return
    val intent = if (Build.VERSION.SDK_INT >= 29) {
        activity.getSystemService(RoleManager::class.java)?.createRequestRoleIntent(RoleManager.ROLE_HOME)
    } else null
    runCatching {
        if (intent != null) activity.startActivityForResult(intent, 1) else activity.startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
    }
}

// MARK: Tiles

private val TileWidth = 168.dp
private val TileShape = Corner.card

/** Hold OK on an app: move it, see its info, or uninstall it. */
private fun appOptions(ctx: android.content.Context, apps: AppsModel, app: TvApp, options: app.realos.stream.ui.OptionsState) {
    val pinned = app.pkg in apps.pinned
    options.show(
                app.label,
                if (pinned) Option("Unpin from the front") { apps.pin(app.pkg, false) } else Option("Move to the front") { apps.pin(app.pkg, true) },
                Option("App info") {
                    runCatching {
                        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + app.pkg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                },
                Option("Uninstall") {
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:" + app.pkg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                },
    )
}

/** One app on the Apps page: its TV banner full bleed, or its icon and name on a plain tile when it has no banner. */
@Composable
fun AppTile(apps: AppsModel, app: TvApp, modifier: Modifier = Modifier.width(TileWidth)) {
    val ctx = LocalContext.current
    val options = LocalOptions.current
    Focusable(
        onClick = { apps.open(ctx, app) },
        onLongClick = { appOptions(ctx, apps, app, options) },
        modifier = modifier.aspectRatio(16f / 9f),
        shape = TileShape,
        scale = 1.1f,
    ) {
        val art = app.art
        if (art != null && app.isBanner) {
            Image(art, app.label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Column(
                Modifier.fillMaxSize().background(C.panel, TileShape).padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (art != null) Image(art, null, Modifier.size(40.dp))
                VSpace(6.dp)
                Txt(app.label, 12.sp, weight = FontWeight.SemiBold, maxLines = 1, align = TextAlign.Center)
            }
        }
    }
}


/** One app in Home's row: its icon and name on a glass tile. */
@Composable
fun AppIconTile(apps: AppsModel, app: TvApp) {
    val ctx = LocalContext.current
    val options = LocalOptions.current
    val shape = Corner.card
    Focusable(
        onClick = { apps.open(ctx, app) },
        onLongClick = { appOptions(ctx, apps, app, options) },
        modifier = Modifier.size(width = 104.dp, height = 82.dp),
        shape = shape,
        scale = 1.1f,
    ) { focused ->
        Column(
            Modifier.fillMaxSize().glass(shape, tint = if (focused) 0.15f else 0.34f).padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            app.icon?.let { Image(it, null, Modifier.size(34.dp)) }
            VSpace(6.dp)
            Txt(app.label, 12.sp, weight = FontWeight.SemiBold, maxLines = 1, align = TextAlign.Center)
        }
    }
}

// MARK: Apps page

/** Every app on the TV, A to Z. */
@Composable
fun AppsPage(apps: AppsModel) {
    LazyVerticalGrid(
        GridCells.Fixed(5),
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Dims.gutter, end = Dims.gutter, top = Dims.contentTop, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.fillMaxWidth().padding(bottom = 4.dp)) { SectionHeading("Your apps", "${apps.all.size}") }
        }
        items(apps.all, key = { it.pkg }) { AppTile(apps, it, Modifier.fillMaxWidth()) }
    }
}
