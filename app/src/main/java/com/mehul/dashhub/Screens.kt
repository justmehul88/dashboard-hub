package com.mehul.dashhub

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import android.webkit.WebChromeClient
import android.webkit.JsResult
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.ProfileStore
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

val Ground = Color(0xFFF6F5F1)
val Ink = Color(0xFF16181D)
val Muted = Color(0xFF5B6068)
val Line = Color(0xFFE3E1DA)
val Accent = Color(0xFF2F5BEA)
private val Tints = listOf(0xFF16181D, 0xFF2F5BEA, 0xFFB4531A, 0xFF1B7A50, 0xFF4B5563, 0xFF5B7BEF)

private fun tintFor(site: String) = Color(Tints[(site.lowercase().hashCode() and 0x7fffffff) % Tints.size])

@Composable
fun HubTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(primary = Accent, background = Ground, surface = Color.White, onSurface = Ink),
        content = content,
    )
}

sealed interface Screen {
    data object Home : Screen
    data object Add : Screen
    data class Viewer(val id: String) : Screen
    data class Saved(val id: String) : Screen
    data object Settings : Screen
    data object SignInHub : Screen
    data class Manage(val id: String) : Screen
    data class ApiKey(val id: String) : Screen
}

@Composable
fun DashApp(store: CardStore, settings: AppSettings, live: Live, incomingLink: String?, onLinkConsumed: () -> Unit) {
    var cards by remember { mutableStateOf(store.loadTwo()) }
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    fun update(list: List<DashCard>) { cards = list; store.save(list) }
    fun setStatus(id: String, st: Status) = update(cards.map { if (it.id == id) it.copy(status = st) else it })

    val online by rememberOnline()
    val appCtx = LocalContext.current
    var crash by remember { mutableStateOf<String?>(java.io.File(appCtx.filesDir, "crash.txt").takeIf { it.exists() }?.readText()) }
    crash?.let { txt ->
        AlertDialog(
            onDismissRequest = { crash = null; java.io.File(appCtx.filesDir, "crash.txt").delete() },
            title = { Text("The app closed last time") },
            text = { Text(txt.take(900), fontSize = 11.sp, modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = { crash = null; java.io.File(appCtx.filesDir, "crash.txt").delete() }) { Text("OK") } },
        )
    }
    var linkUrl by remember { mutableStateOf<String?>(null) }
    var chooser by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(incomingLink) {
        val link = incomingLink ?: return@LaunchedEffect
        val matches = cards.filter { sameSite(link, it.url) }
        when {
            matches.isEmpty() -> Toast.makeText(appCtx, "No card for this site yet. Add it first.", Toast.LENGTH_LONG).show()
            matches.size == 1 -> { linkUrl = link; screen = Screen.Viewer(matches[0].id) }
            else -> chooser = link
        }
        onLinkConsumed()
    }
    val scope = rememberCoroutineScope()
    var statsMap by remember { mutableStateOf(live.stats.all()) }
    var keyTick by remember { mutableStateOf(0) }
    fun refresh(card: DashCard) {
        val k = live.keys.get(card.id) ?: return
        scope.launch {
            val r = withContext(Dispatchers.IO) { DubApi.fetch(k) }
            r.onSuccess { live.stats.set(card.id, it); statsMap = statsMap + (card.id to it) }
        }
    }
    LaunchedEffect(cards.map { it.id }, online) {
        if (online) cards.filter { live.keys.has(it.id) }.forEach { refresh(it) }
    }

    Surface(Modifier.fillMaxSize(), color = Ground) {
        val showNav = screen is Screen.Home || screen is Screen.SignInHub || screen is Screen.Settings
        Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
        when (val s = screen) {
            Screen.Home -> HomeScreen(
                cards = cards,
                stats = statsMap,
                onOpen = { linkUrl = null; screen = Screen.Viewer(it.id) },
                onRefresh = { cards.forEach { refresh(it) } },
                onApiKey = { screen = Screen.ApiKey(it.id) },
            )
            Screen.SignInHub -> SignInScreen(cards = cards, onOpen = { linkUrl = null; screen = Screen.Viewer(it.id) })
            Screen.Add -> {
                BackHandler { screen = Screen.Home }
                AddScreen(
                    onBack = { screen = Screen.Home },
                    onSave = { c -> update(cards + c); screen = Screen.Viewer(c.id) },
                )
            }
            is Screen.Viewer -> {
                val card = cards.firstOrNull { it.id == s.id }
                if (card == null) {
                    LaunchedEffect(Unit) { screen = Screen.Home }
                } else {
                    GeckoViewerScreen(
                        card = card,
                        siblings = cards.filter { it.id != card.id },
                        onSwitch = { linkUrl = null; screen = Screen.Viewer(it.id) },
                        onClose = { linkUrl = null; screen = Screen.Home },
                        startUrl = linkUrl,
                        onSignedIn = { setStatus(card.id, Status.SIGNED_IN); screen = Screen.Saved(card.id) },
                        onExpired = { setStatus(card.id, Status.EXPIRED) },
                    )
                }
            }
            Screen.Settings -> {
                BackHandler { screen = Screen.Home }
                SettingsScreen(
                    cards = cards,
                    settings = settings,
                    onBack = { screen = Screen.Home },
                    onManage = { screen = Screen.Manage(it.id) },
                    onClearAll = {
                        cards.forEach { clearSession(it) }
                        update(cards.map { it.copy(status = Status.NEW) })
                    },
                )
            }
            is Screen.Manage -> {
                val card = cards.firstOrNull { it.id == s.id }
                BackHandler { screen = Screen.Settings }
                if (card == null) {
                    LaunchedEffect(Unit) { screen = Screen.Settings }
                } else {
                    ManageScreen(
                        card = card,
                        onBack = { screen = Screen.Settings },
                        onSave = { label, url ->
                            update(cards.map { if (it.id == card.id) it.copy(account = label.trim(), url = normalizeUrl(url)) else it })
                            screen = Screen.Settings
                        },
                        showLive = isDubCard(card),
                        connected = keyTick >= 0 && live.keys.has(card.id),
                        onApiKey = { screen = Screen.ApiKey(card.id) },
                        onSignOut = { clearSession(card); setStatus(card.id, Status.NEW); screen = Screen.Settings },
                        onRemove = {
                            clearSession(card); live.keys.remove(card.id); live.stats.remove(card.id)
                            statsMap = statsMap - card.id
                            update(cards.filter { it.id != card.id }); screen = Screen.Settings
                        },
                    )
                }
            }
            is Screen.ApiKey -> {
                val card = cards.firstOrNull { it.id == s.id }
                BackHandler { screen = Screen.Manage(s.id) }
                if (card == null) {
                    LaunchedEffect(Unit) { screen = Screen.Settings }
                } else {
                    ApiKeyScreen(
                        card = card,
                        hasKey = keyTick >= 0 && live.keys.has(card.id),
                        stats = statsMap[card.id],
                        onBack = { screen = Screen.Manage(card.id) },
                        onSaved = { key, st ->
                            live.keys.set(card.id, key); live.stats.set(card.id, st)
                            statsMap = statsMap + (card.id to st); keyTick++
                        },
                        onRemove = {
                            live.keys.remove(card.id); live.stats.remove(card.id)
                            statsMap = statsMap - card.id; keyTick++
                        },
                    )
                }
            }
            is Screen.Saved -> {
                val card = cards.firstOrNull { it.id == s.id }
                BackHandler { screen = Screen.Home }
                if (card == null) {
                    LaunchedEffect(Unit) { screen = Screen.Home }
                } else {
                    SavedScreen(
                        card = card,
                        onOpen = { screen = Screen.Viewer(card.id) },
                        onAddAnother = { screen = Screen.Add },
                    )
                }
            }
        }
        }
        if (showNav) BottomNav(
            current = screen,
            onHome = { screen = Screen.Home },
            onSignIn = { screen = Screen.SignInHub },
            onSettings = { screen = Screen.Settings },
        )
        }
    }
    chooser?.let { link ->
        val matches = cards.filter { sameSite(link, it.url) }
        AlertDialog(
            onDismissRequest = { chooser = null },
            title = { Text("Sign in to which card?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    matches.forEach { c ->
                        OutlinedButton(
                            onClick = { linkUrl = link; screen = Screen.Viewer(c.id); chooser = null },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) { Text("${c.site} · ${c.account}") }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { chooser = null }) { Text("Cancel") } },
        )
    }
}

@Composable
fun HomeScreen(
    cards: List<DashCard>,
    stats: Map<String, Stats>,
    onOpen: (DashCard) -> Unit,
    onRefresh: () -> Unit,
    onApiKey: (DashCard) -> Unit,
) {
    val online by rememberOnline()
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Dashboards", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text(if (online) "Tap a card to open it" else "You are offline", fontSize = 13.sp, color = Muted)
            }
            IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh numbers")
            }
        }
        val expired = cards.filter { it.status == Status.EXPIRED }
        if (expired.isNotEmpty()) {
            Text(
                expired.joinToString(", ") { it.site } + " needs login",
                fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color(0xFF7A4300),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                    .clip(RoundedCornerShape(12.dp)).background(Color(0xFFFFF1E0)).padding(12.dp),
            )
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            cards.forEach { c -> DashCardView(c, stats[c.id], online, onOpen, onApiKey) }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun DashCardView(c: DashCard, st: Stats?, online: Boolean, onOpen: (DashCard) -> Unit, onApiKey: (DashCard) -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White)
            .border(1.dp, Line, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(tintFor(c.site)), contentAlignment = Alignment.Center) {
                Text(c.site.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            }
            Column(Modifier.weight(1f)) {
                Text(c.site, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                Text(c.account, fontSize = 13.sp, color = Muted)
            }
            StatusPill(c.status)
        }
        if (st != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text(fmtNum(st.clicks), fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Text(if (online) "clicks · last 7 days" else "clicks · saved ${ago(st.at)}", fontSize = 13.sp, color = Muted)
                }
                Row(Modifier.height(48.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    st.bars.forEach { h ->
                        Box(Modifier.width(9.dp).height((h * 48 / 28).dp).clip(RoundedCornerShape(2.dp)).background(tintFor(c.site)))
                    }
                }
            }
            if (st.leads > 0 || st.sales > 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiniStat("Leads", fmtNum(st.leads), Modifier.weight(1f))
                    MiniStat("Sales", fmtNum(st.sales), Modifier.weight(1f))
                    MiniStat("Revenue", "$" + java.text.NumberFormat.getInstance().format(st.revenueCents / 100), Modifier.weight(1f))
                }
            }
        } else if (isDubCard(c)) {
            Text("Add your Dub API key to see clicks here.", fontSize = 14.sp, color = Muted)
            OutlinedButton(onClick = { onApiKey(c) }, modifier = Modifier.fillMaxWidth().height(44.dp)) { Text("Connect API key") }
        }
        val ctxSnap = LocalContext.current
        val snap = snapFile(ctxSnap, c.id)
        val bmp = remember(c.id, snap.lastModified()) { if (snap.exists()) android.graphics.BitmapFactory.decodeFile(snap.path) else null }
        if (bmp != null) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Dashboard · updated ${ago(snap.lastModified())}", fontSize = 12.sp, color = Muted)
                Image(
                    bitmap = bmp.asImageBitmap(), contentDescription = "Latest view of ${c.site} dashboard",
                    contentScale = ContentScale.Crop, alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, Line, RoundedCornerShape(12.dp)),
                )
            }
        } else if (!isDubCard(c)) {
            Text("Open the dashboard once. Its numbers will show here after that.", fontSize = 14.sp, color = Muted)
        }
        val ctx = LocalContext.current
        Button(onClick = { onOpen(c) }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
            Text(if (c.status == Status.SIGNED_IN) "Open dashboard" else "Sign in", fontSize = 15.sp)
        }
        TextButton(onClick = { openInChrome(ctx, c.url) }, modifier = Modifier.fillMaxWidth()) {
            Text("Open in Chrome instead", fontSize = 13.sp)
        }
    }
}

private data class Preset(val site: String, val url: String)

private val presets = listOf(
    Preset("Dub", "https://app.dub.co"),
    Preset("Framer", "https://framer.com/projects"),
    Preset("Craftwork", ""),
    Preset("Getly", ""),
)

@Composable
fun AddScreen(onBack: () -> Unit, onSave: (DashCard) -> Unit) {
    var site by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var account by remember { mutableStateOf("Account A") }
    val ok = site.isNotBlank() && url.isNotBlank() && account.isNotBlank()
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text("Add dashboard", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("QUICK PICK", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Muted)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowItems(presets) { p ->
                    AssistChip(
                        onClick = { site = p.site; if (p.url.isNotEmpty()) url = p.url },
                        label = { Text(p.site) },
                        modifier = Modifier.height(44.dp),
                    )
                }
            }
            OutlinedTextField(site, { site = it }, label = { Text("Site name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(url, { url = it }, label = { Text("Dashboard URL") }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("https://") })
            OutlinedTextField(
                account, { account = it }, label = { Text("Account label") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("Same site, second login? Give it its own label. It gets its own saved session.") },
            )
            Text("Sign in with the email link. Google sign-in is blocked inside apps by Google.", fontSize = 14.sp, color = Muted)
        }
        Button(
            onClick = { onSave(newCard(site, account, url)) },
            enabled = ok,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp).height(52.dp),
        ) { Text("Open and sign in", fontSize = 16.sp) }
    }
}

private fun baseHost(url: String): String {
    val h = Uri.parse(url).host ?: return ""
    val parts = h.split(".")
    return if (parts.size >= 2) parts.takeLast(2).joinToString(".") else h
}

private fun sameSite(a: String, b: String) = baseHost(a).isNotEmpty() && baseHost(a) == baseHost(b)

fun looksLikeLogin(url: String?): Boolean {
    if (url == null) return false
    val uri = Uri.parse(url.lowercase())
    if ((uri.host ?: "").contains("accounts.google")) return true
    val path = uri.path ?: ""
    return listOf("/login", "/signin", "/sign-in", "/log-in", "/sign_in", "/auth/login").any { path.contains(it) }
}

@Composable
fun StatusPill(status: Status) {
    val (label, bg, fg) = when (status) {
        Status.SIGNED_IN -> Triple("Signed in", Color(0xFFE3F4EB), Color(0xFF14633F))
        Status.EXPIRED -> Triple("Login needed", Color(0xFFFFF1E0), Color(0xFF7A4300))
        Status.NEW -> Triple("Not signed in", Color(0xFFECEAE4), Color(0xFF16181D))
    }
    Text(
        label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = fg,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(bg).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
fun SavedScreen(card: DashCard, onOpen: () -> Unit, onAddAnother: () -> Unit) {
    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(88.dp).clip(CircleShape).background(Color(0xFFE3F4EB)), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF14633F), modifier = Modifier.size(44.dp))
            }
            Spacer(Modifier.height(20.dp))
            Text("${card.site} · ${card.account} is ready", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
            Spacer(Modifier.height(8.dp))
            Text(
                "Session saved on this phone. You will not need to sign in again unless the site logs you out.",
                fontSize = 15.sp, color = Muted,
            )
        }
        Button(onClick = onOpen, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Open dashboard", fontSize = 16.sp) }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onAddAnother, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Add another", fontSize = 16.sp) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ViewerScreen(
    card: DashCard,
    siblings: List<DashCard>,
    onSwitch: (DashCard) -> Unit,
    onClose: () -> Unit,
    onSignedIn: () -> Unit,
    onExpired: () -> Unit,
    startUrl: String? = null,
    googleOk: Boolean = false,
) {
    var web by remember(card.id) { mutableStateOf<WebView?>(null) }
    var loading by remember(card.id) { mutableStateOf(true) }
    var overlayDismissed by remember(card.id) { mutableStateOf(startUrl != null) }
    var loadError by remember(card.id) { mutableStateOf(false) }
    var pageInfo by remember(card.id) { mutableStateOf("") }
    var showPasteDialog by remember(card.id) { mutableStateOf(false) }
    var pasteText by remember(card.id) { mutableStateOf("") }
    var googleBlocked by remember(card.id) { mutableStateOf(false) }
    val imeVisible = WindowInsets.isImeVisible
    val online by rememberOnline()
    val isolated = remember { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }
    val status = rememberUpdatedState(card.status)
    val expiredCb = rememberUpdatedState(onExpired)
    val showExpired = card.status == Status.EXPIRED && !overlayDismissed
    val signingIn = card.status != Status.SIGNED_IN && !showExpired
    val loaded = remember(card.id) { arrayOfNulls<String>(1) }
    val context = LocalContext.current
    fun pasteLink() {
        val cm = context.getSystemService(ClipboardManager::class.java)
        val raw = runCatching { cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString() }.getOrNull()
        val link = extractLink(raw)
        if (link != null && web != null) {
            Toast.makeText(context, "Opening link from ${Uri.parse(link).host}", Toast.LENGTH_SHORT).show()
            web?.loadUrl(link)
        } else {
            // Some phones don't let apps read the clipboard silently. The box below uses normal paste.
            pasteText = ""
            showPasteDialog = true
        }
    }
    BackHandler { if (web?.canGoBack() == true) web?.goBack() else onClose() }
    DisposableEffect(card.id) { onDispose { web?.destroy() } }
    LaunchedEffect(startUrl) {
        if (startUrl != null && startUrl != loaded[0]) { web?.loadUrl(startUrl); loaded[0] = startUrl }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        if (!imeVisible) Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to all dashboards")
            }
            Column(Modifier.weight(1f)) {
                Text(card.site, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text(card.account, fontSize = 13.sp, color = Muted)
            }
        }
        if (siblings.isNotEmpty() && !signingIn && !imeVisible) {
            LazyRow(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowItems(siblings) { s ->
                    AssistChip(onClick = { onSwitch(s) }, label = { Text("${s.site} · ${s.account}") }, modifier = Modifier.height(44.dp))
                }
            }
        }
        if (!isolated) {
            Text(
                "Your WebView is too old for separate logins per account. Update Android System WebView.",
                fontSize = 12.sp, color = Color(0xFF7A4300),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (loading && !showExpired && !loadError) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (showExpired) {
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(28.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Session expired", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
                Spacer(Modifier.height(8.dp))
                Text("${card.site} signed you out. Your other cards still work.", fontSize = 15.sp, color = Muted)
                Spacer(Modifier.height(24.dp))
                Button(onClick = { overlayDismissed = true }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text("Sign in again", fontSize = 16.sp)
                }
            }
        } else if (loadError) {
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(28.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(if (online) "Couldn't load ${card.site}" else "You are offline", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (online) "The site didn't respond. Try again in a moment." else "Connect to the internet and try again.",
                    fontSize = 15.sp, color = Muted,
                )
                Spacer(Modifier.height(24.dp))
                Button(onClick = { loadError = false; loading = true }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text("Try again", fontSize = 16.sp)
                }
            }
        } else {
            key(card.id) {
                AndroidView(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            if (isolated) {
                                val name = "acct_${card.id}"
                                ProfileStore.getInstance().getOrCreateProfile(name)
                                WebViewCompat.setProfile(this, name)
                            }
                            settings.javaScriptEnabled = true
                            if (googleOk) {
                                // Look like a normal Chrome so Google's sign-in page loads. Experimental.
                                settings.userAgentString = settings.userAgentString.replace("; wv", "").replace(" Version/4.0", "")
                                if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                                    WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
                                }
                            }
                            settings.domStorageEnabled = true
                            settings.javaScriptCanOpenWindowsAutomatically = true
                            settings.setSupportMultipleWindows(true)
                            android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            val main = this
                            webChromeClient = object : WebChromeClient() {
                                // Sign-in buttons often open a popup window. Load it in this same page instead.
                                override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message?): Boolean {
                                    val tmp = WebView(view!!.context)
                                    tmp.webViewClient = object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(v: WebView?, r: WebResourceRequest?): Boolean {
                                            r?.url?.let { main.loadUrl(it.toString()) }
                                            return true
                                        }
                                    }
                                    (resultMsg?.obj as? WebView.WebViewTransport)?.webView = tmp
                                    resultMsg?.sendToTarget()
                                    return true
                                }
                                override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean { result?.confirm(); return true }
                                override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean { result?.confirm(); return true }
                            }
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    if (!googleOk && request?.url?.host == "accounts.google.com") {
                                        googleBlocked = true
                                        return true
                                    }
                                    return false
                                }
                                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                                    if (request?.isForMainFrame == true) { loading = false; loadError = true }
                                }
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    loading = false
                                    pageInfo = (view?.title ?: "") + " · " + (Uri.parse(url ?: "").host ?: "")
                                    if (status.value == Status.SIGNED_IN && looksLikeLogin(url)) expiredCb.value()
                                }
                                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) { loading = true }
                            }
                            loadUrl(startUrl ?: card.url)
                            loaded[0] = startUrl
                            web = this
                        }
                    },
                )
            }
        }
        if (!imeVisible) {
            if (signingIn && pageInfo.isNotBlank()) {
                Text("Page: $pageInfo", fontSize = 12.sp, color = Muted, maxLines = 1, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
            }
            Row(Modifier.fillMaxWidth().background(Color.White).border(1.dp, Line).height(64.dp)) {
                NavItem(Icons.Default.Home, "Home", false, onClose)
                NavItem(Icons.Default.Refresh, "Reload", false) { web?.reload() }
                NavItem(Icons.Default.Edit, "Paste link", false) { pasteLink() }
                NavItem(Icons.Default.Check, "Signed in", true, onSignedIn)
            }
        }
    }
    if (showPasteDialog) {
        AlertDialog(
            onDismissRequest = { showPasteDialog = false },
            title = { Text("Paste login link") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Press and hold the box, tap Paste, then tap Open.", fontSize = 14.sp, color = Muted)
                    OutlinedTextField(pasteText, { pasteText = it }, modifier = Modifier.fillMaxWidth(), minLines = 3)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val l = extractLink(pasteText)
                    if (l != null) { showPasteDialog = false; web?.loadUrl(l) }
                    else Toast.makeText(context, "That doesn't look like a link.", Toast.LENGTH_SHORT).show()
                }) { Text("Open") }
            },
            dismissButton = { TextButton(onClick = { showPasteDialog = false }) { Text("Cancel") } },
        )
    }
    if (googleBlocked) {
        AlertDialog(
            onDismissRequest = { googleBlocked = false },
            title = { Text("Google sign-in is blocked") },
            text = { Text("Google does not allow sign-in inside apps. On the site, use \"Continue with email\" instead, then paste the login link from your email.") },
            confirmButton = { TextButton(onClick = { googleBlocked = false }) { Text("OK") } },
        )
    }
}

fun extractLink(raw: String?): String? =
    raw?.let { Regex("https://\\S+").find(it)?.value?.trimEnd('.', ',', ')', '>', '"') }

@Composable
fun LockScreen(onUnlock: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Ground)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .systemBarsPadding().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Dashboard Hub", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
        Spacer(Modifier.height(8.dp))
        Text("Locked. Use your fingerprint or phone PIN.", fontSize = 15.sp, color = Muted)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onUnlock, modifier = Modifier.height(52.dp)) { Text("Unlock", fontSize = 16.sp) }
    }
}

@Composable
private fun SectionLabel(t: String) {
    Text(t, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Muted, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
}

@Composable
fun SettingsScreen(
    cards: List<DashCard>,
    settings: AppSettings,
    onBack: () -> Unit,
    onManage: (DashCard) -> Unit,
    onClearAll: () -> Unit,
) {
    var lockOn by remember { mutableStateOf(settings.lockEnabled) }
    var delay by remember { mutableStateOf(settings.lockDelaySec) }
    var googleOn by remember { mutableStateOf(settings.googleLogin) }
    var shotsOn by remember { mutableStateOf(settings.blockScreens) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmOff by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text("Settings", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionLabel("ACCOUNTS")
            if (cards.isEmpty()) Text("No dashboards yet.", color = Muted, fontSize = 15.sp)
            cards.forEach { c ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White)
                        .border(1.dp, Line, RoundedCornerShape(14.dp)).clickable { onManage(c) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(tintFor(c.site)), contentAlignment = Alignment.Center) {
                        Text(c.site.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(c.site, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                        Text(c.account, fontSize = 12.sp, color = Muted)
                    }
                    StatusPill(c.status)
                }
            }
            SectionLabel("SECURITY")
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White)
                    .border(1.dp, Line, RoundedCornerShape(14.dp)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("App lock", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Ink)
                    Text("Fingerprint or phone PIN", fontSize = 12.sp, color = Muted)
                }
                Switch(checked = lockOn, onCheckedChange = { on ->
                    if (on) { lockOn = true; settings.lockEnabled = true } else confirmOff = true
                })
            }
            if (lockOn) {
                Text("Lock after leaving the app", fontSize = 13.sp, color = Muted)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowItems(listOf("Immediately" to 0, "1 minute" to 60, "5 minutes" to 300)) { (label, sec) ->
                        FilterChip(
                            selected = delay == sec,
                            onClick = { delay = sec; settings.lockDelaySec = sec },
                            label = { Text(label) },
                            modifier = Modifier.height(44.dp),
                        )
                    }
                }
            }
            SectionLabel("SIGN IN")
            SwitchRow("Google sign-in", "Experimental. Google may still block it.", googleOn) { googleOn = it; settings.googleLogin = it }
            SectionLabel("PRIVACY")
            SwitchRow("Block screenshots", "Applies next time you open the app", shotsOn) { shotsOn = it; settings.blockScreens = it }
            SectionLabel("EMAIL LINKS")
            Text(
                "Open Dub and Framer login links from your email directly in this app. Turn on \"Open supported links\" and add the Dub and Framer addresses.",
                fontSize = 13.sp, color = Muted,
            )
            OutlinedButton(
                onClick = {
                    val action = if (Build.VERSION.SDK_INT >= 31) Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS else Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                    runCatching { ctx.startActivity(Intent(action, Uri.parse("package:${ctx.packageName}"))) }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Open link settings") }
            SectionLabel("DATA")
            OutlinedButton(
                onClick = {
                    val text = cards.joinToString("\n") { "${it.site} · ${it.account}: ${it.url}" }
                    val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
                    ctx.startActivity(Intent.createChooser(send, "Export card list"))
                },
                enabled = cards.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Export card list (names and URLs only)") }
            OutlinedButton(
                onClick = { confirmClear = true },
                enabled = cards.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Clear all sessions", color = Color(0xFF9A2A2A)) }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear all sessions?") },
            text = { Text("You will be signed out of every account and need to sign in again.") },
            confirmButton = { TextButton(onClick = { onClearAll(); confirmClear = false }) { Text("Clear") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
    if (confirmOff) {
        AlertDialog(
            onDismissRequest = { confirmOff = false },
            title = { Text("Turn off app lock?") },
            text = { Text("Anyone who can open your phone and this app will see your dashboards.") },
            confirmButton = { TextButton(onClick = { lockOn = false; settings.lockEnabled = false; confirmOff = false }) { Text("Turn off") } },
            dismissButton = { TextButton(onClick = { confirmOff = false }) { Text("Keep on") } },
        )
    }
}

@Composable
fun ManageScreen(
    card: DashCard,
    onBack: () -> Unit,
    onSave: (String, String) -> Unit,
    onSignOut: () -> Unit,
    onRemove: () -> Unit,
    showLive: Boolean,
    connected: Boolean,
    onApiKey: () -> Unit,
) {
    var label by remember(card.id) { mutableStateOf(card.account) }
    var url by remember(card.id) { mutableStateOf(card.url) }
    var dialog by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column {
                Text("${card.site} · ${card.account}", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("Manage this card", fontSize = 13.sp, color = Muted)
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            OutlinedTextField(label, { label = it }, label = { Text("Account label") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(url, { url = it }, label = { Text("Dashboard URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            StatusPill(card.status)
            if (showLive) {
                OutlinedButton(onClick = onApiKey, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text(if (connected) "Live numbers: connected" else "Connect live numbers (Dub API)")
                }
            }
        }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = { onSave(label, url) },
                enabled = label.isNotBlank() && url.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Save changes", fontSize = 16.sp) }
            OutlinedButton(onClick = { dialog = "signout" }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("Sign out of this account", fontSize = 16.sp)
            }
            OutlinedButton(onClick = { dialog = "remove" }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("Remove card", fontSize = 16.sp, color = Color(0xFF9A2A2A))
            }
        }
    }
    dialog?.let { d ->
        val remove = d == "remove"
        AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(if (remove) "Remove this card?" else "Sign out of this account?") },
            text = {
                Text(
                    if (remove) "The card and its saved login are removed from this phone."
                    else "The saved login is deleted. You will sign in again next time you open it.",
                )
            },
            confirmButton = {
                TextButton(onClick = { dialog = null; if (remove) onRemove() else onSignOut() }) { Text(if (remove) "Remove" else "Sign out") }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
        )
    }
}

private fun isOnline(ctx: Context): Boolean {
    val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return true
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

@Composable
fun rememberOnline(): State<Boolean> {
    val ctx = LocalContext.current
    val state = remember { mutableStateOf(isOnline(ctx)) }
    DisposableEffect(Unit) {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { state.value = isOnline(ctx) }
            override fun onLost(network: Network) { state.value = isOnline(ctx) }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { state.value = isOnline(ctx) }
        }
        cm?.registerDefaultNetworkCallback(cb)
        onDispose { cm?.unregisterNetworkCallback(cb) }
    }
    return state
}

fun fmtNum(n: Long): String = java.text.NumberFormat.getInstance().format(n)

fun ago(at: Long): String {
    val m = (System.currentTimeMillis() - at) / 60_000
    return when {
        m < 1 -> "just now"
        m < 60 -> "${m}m ago"
        m < 60 * 24 -> "${m / 60}h ago"
        else -> "${m / (60 * 24)}d ago"
    }
}

@Composable
fun ApiKeyScreen(
    card: DashCard,
    hasKey: Boolean,
    stats: Stats?,
    onBack: () -> Unit,
    onSaved: (String, Stats) -> Unit,
    onRemove: () -> Unit,
) {
    var key by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var good by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column {
                Text("Connect Dub API", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("${card.site} · ${card.account}", fontSize = 13.sp, color = Muted)
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("1. Open Dub, then Settings, then API Keys.", fontSize = 15.sp, color = Ink)
            Text("2. Create a key with read-only access.", fontSize = 15.sp, color = Ink)
            Text("3. Paste it below. Dub analytics needs a paid plan.", fontSize = 15.sp, color = Ink)
            OutlinedTextField(
                key, { key = it },
                label = { Text(if (hasKey) "New API key (replaces the saved one)" else "API key") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("Stored encrypted on this phone only.") },
            )
            msg?.let {
                Text(
                    it, fontSize = 14.sp, color = if (good) Color(0xFF14633F) else Color(0xFF9A2A2A),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(if (good) Color(0xFFE3F4EB) else Color(0xFFFBE9E9)).padding(12.dp),
                )
            }
            if (hasKey && stats != null) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).border(1.dp, Line, RoundedCornerShape(16.dp)).padding(14.dp)) {
                    Text("LATEST", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Muted)
                    Text(fmtNum(stats.clicks), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Text("clicks, last 7 days · ${ago(stats.at)}", fontSize = 13.sp, color = Muted)
                }
            }
        }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    scope.launch {
                        busy = true; msg = null
                        val k = key.trim()
                        val r = withContext(Dispatchers.IO) { DubApi.fetch(k) }
                        r.onSuccess { onSaved(k, it); key = ""; good = true; msg = "Connected. ${fmtNum(it.clicks)} clicks in the last 7 days." }
                        r.onFailure { good = false; msg = it.message }
                        busy = false
                    }
                },
                enabled = key.isNotBlank() && !busy,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (busy) "Testing..." else "Save and test", fontSize = 16.sp) }
            if (hasKey) {
                OutlinedButton(onClick = { onRemove(); good = false; msg = "Key removed." }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text("Remove key", fontSize = 16.sp, color = Color(0xFF9A2A2A))
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White)
            .border(1.dp, Line, RoundedCornerShape(14.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Ink)
            Text(sub, fontSize = 12.sp, color = Muted)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun RowScope.NavItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val tint = if (selected) Accent else Muted
    Column(
        Modifier.weight(1f).fillMaxHeight().clickable(onClick = onClick),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Text(label, fontSize = 12.sp, color = tint, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
    }
}

@Composable
fun BottomNav(current: Screen, onHome: () -> Unit, onSignIn: () -> Unit, onSettings: () -> Unit) {
    Surface(color = Color.White, modifier = Modifier.fillMaxWidth().border(1.dp, Line)) {
        Row(Modifier.navigationBarsPadding().height(64.dp)) {
            NavItem(Icons.Default.Home, "Home", current is Screen.Home, onHome)
            NavItem(Icons.Default.Person, "Sign in", current is Screen.SignInHub, onSignIn)
            NavItem(Icons.Default.Settings, "Settings", current is Screen.Settings, onSettings)
        }
    }
}

@Composable
fun SignInScreen(cards: List<DashCard>, onOpen: (DashCard) -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(16.dp))
        Text("Sign in", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Ink)
        Text("Pick a site, sign in once, it stays signed in", fontSize = 13.sp, color = Muted)
        Spacer(Modifier.height(16.dp))
        cards.forEach { c ->
            Column(
                Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(16.dp)).background(Color.White)
                    .border(1.dp, Line, RoundedCornerShape(16.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(tintFor(c.site)), contentAlignment = Alignment.Center) {
                        Text(c.site.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(c.site, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                        Text(c.account, fontSize = 13.sp, color = Muted)
                    }
                    StatusPill(c.status)
                }
                val ctx = LocalContext.current
                Button(onClick = { onOpen(c) }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Sign in with email") }
                TextButton(onClick = { openInChrome(ctx, c.url) }, modifier = Modifier.fillMaxWidth()) { Text("Use Google in Chrome instead", fontSize = 13.sp) }
            }
        }
        Column(
            Modifier.fillMaxWidth().padding(bottom = 16.dp).clip(RoundedCornerShape(16.dp)).background(Color.White)
                .border(1.dp, Line, RoundedCornerShape(16.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Email login (in the app)", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Text("Enter your email on the site. When the email arrives, press and hold the sign-in link, choose Copy link address, then tap Paste link in the bottom bar. Tap Signed in when done.", fontSize = 13.sp, color = Muted)
            Text("Google", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Text("Google blocks sign-in inside apps. Use the Chrome button if you only have a Google login.", fontSize = 13.sp, color = Muted)
            Text("GitHub and SSO", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Text("These work in Chrome too.", fontSize = 13.sp, color = Muted)
        }
    }
}

/** Opens the site in Chrome (Custom Tab). Chrome has your Google accounts, so "Continue with Google" works and logins stay saved. */
fun openInChrome(ctx: Context, url: String) {
    try {
        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(ctx, Uri.parse(url))
    } catch (e: Exception) {
        ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

fun snapFile(ctx: Context, id: String) = java.io.File(ctx.filesDir, "snap_$id.jpg")

@Composable
private fun MiniStat(label: String, value: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(Ground).padding(10.dp)) {
        Text(label, fontSize = 12.sp, color = Muted)
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink)
    }
}
