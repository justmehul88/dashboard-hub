package com.mehul.dashhub

import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

private val Ground = Color(0xFFF6F5F1)
private val Ink = Color(0xFF16181D)
private val Muted = Color(0xFF5B6068)
private val Line = Color(0xFFE3E1DA)
private val Accent = Color(0xFF2F5BEA)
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
}

@Composable
fun DashApp(store: CardStore) {
    var cards by remember { mutableStateOf(store.load()) }
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    fun update(list: List<DashCard>) { cards = list; store.save(list) }
    fun setStatus(id: String, st: Status) = update(cards.map { if (it.id == id) it.copy(status = st) else it })

    Surface(Modifier.fillMaxSize(), color = Ground) {
        when (val s = screen) {
            Screen.Home -> HomeScreen(
                cards = cards,
                onOpen = { screen = Screen.Viewer(it.id) },
                onAdd = { screen = Screen.Add },
                onDelete = { c -> update(cards.filter { it.id != c.id }) },
            )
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
                    ViewerScreen(
                        card = card,
                        siblings = cards.filter { it.id != card.id },
                        onSwitch = { screen = Screen.Viewer(it.id) },
                        onClose = { screen = Screen.Home },
                        onSignedIn = { setStatus(card.id, Status.SIGNED_IN); screen = Screen.Saved(card.id) },
                        onExpired = { setStatus(card.id, Status.EXPIRED) },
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
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(cards: List<DashCard>, onOpen: (DashCard) -> Unit, onAdd: () -> Unit, onDelete: (DashCard) -> Unit) {
    var toDelete by remember { mutableStateOf<DashCard?>(null) }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Dashboards", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("Tap to open. Long-press to remove.", fontSize = 13.sp, color = Muted)
            }
            FilledIconButton(onClick = onAdd, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.Add, contentDescription = "Add dashboard")
            }
        }
        val expired = cards.filter { it.status == Status.EXPIRED }
        if (expired.isNotEmpty()) {
            Text(
                expired.joinToString(", ") { "${it.site} · ${it.account}" } + " needs login",
                fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color(0xFF7A4300),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                    .clip(RoundedCornerShape(12.dp)).background(Color(0xFFFFF1E0)).padding(12.dp),
            )
        }
        if (cards.isEmpty()) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No dashboards yet", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
                Spacer(Modifier.height(8.dp))
                Text("Add Dub, Framer, Craftwork, Getly or any site. Sign in once and it stays signed in.", color = Muted, fontSize = 15.sp)
                Spacer(Modifier.height(20.dp))
                Button(onClick = onAdd, modifier = Modifier.height(52.dp)) { Text("Add your first dashboard") }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(cards, key = { it.id }) { c ->
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .border(1.dp, Line, RoundedCornerShape(16.dp))
                            .combinedClickable(onClick = { onOpen(c) }, onLongClick = { toDelete = c })
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(tintFor(c.site)),
                            contentAlignment = Alignment.Center,
                        ) { Text(c.site.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp) }
                        Column {
                            Text(c.site, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                            Text(c.account, fontSize = 13.sp, color = Muted)
                        }
                        StatusPill(c.status)
                    }
                }
            }
        }
    }
    toDelete?.let { c ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Remove ${c.site} · ${c.account}?") },
            text = { Text("The card is removed from the list. Its saved login stays on this phone.") },
            confirmButton = { TextButton(onClick = { onDelete(c); toDelete = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } },
        )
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
            Text("Sign in with email or a magic link. Google sign-in is blocked inside apps.", fontSize = 14.sp, color = Muted)
        }
        Button(
            onClick = { onSave(newCard(site, account, url)) },
            enabled = ok,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp).height(52.dp),
        ) { Text("Open and sign in", fontSize = 16.sp) }
    }
}

private fun looksLikeLogin(url: String?): Boolean {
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

@Composable
fun ViewerScreen(
    card: DashCard,
    siblings: List<DashCard>,
    onSwitch: (DashCard) -> Unit,
    onClose: () -> Unit,
    onSignedIn: () -> Unit,
    onExpired: () -> Unit,
) {
    var web by remember(card.id) { mutableStateOf<WebView?>(null) }
    var loading by remember(card.id) { mutableStateOf(true) }
    var overlayDismissed by remember(card.id) { mutableStateOf(false) }
    val isolated = remember { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }
    val status = rememberUpdatedState(card.status)
    val expiredCb = rememberUpdatedState(onExpired)
    val showExpired = card.status == Status.EXPIRED && !overlayDismissed
    val signingIn = card.status != Status.SIGNED_IN && !showExpired
    BackHandler { if (web?.canGoBack() == true) web?.goBack() else onClose() }
    DisposableEffect(card.id) { onDispose { web?.destroy() } }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to all dashboards")
            }
            Column(Modifier.weight(1f)) {
                Text(card.site, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text(card.account, fontSize = 13.sp, color = Muted)
            }
            IconButton(onClick = { web?.reload() }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.Refresh, contentDescription = "Reload")
            }
        }
        if (siblings.isNotEmpty()) {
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
        if (signingIn) {
            Text(
                "Signing in as ${card.site} · ${card.account}. This session is saved only for this card.",
                fontSize = 14.sp, color = Color(0xFF2B3A66),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(12.dp)).background(Color(0xFFEEF2FE)).padding(12.dp),
            )
        }
        if (loading && !showExpired) LinearProgressIndicator(Modifier.fillMaxWidth())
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
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    loading = false
                                    if (status.value == Status.SIGNED_IN && looksLikeLogin(url)) expiredCb.value()
                                }
                                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) { loading = true }
                            }
                            loadUrl(card.url)
                            web = this
                        }
                    },
                )
            }
        }
        if (signingIn) {
            Button(
                onClick = onSignedIn,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp).height(52.dp),
            ) { Text("I'm signed in", fontSize = 16.sp) }
        }
    }
}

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
