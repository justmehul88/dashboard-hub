package com.mehul.dashhub

import android.content.ClipboardManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView

private var runtime: GeckoRuntime? = null
private fun rt(ctx: android.content.Context): GeckoRuntime =
    runtime ?: GeckoRuntime.create(ctx.applicationContext).also { runtime = it }

/**
 * Same screen as before, but the page runs on the Firefox engine (GeckoView) instead of Android WebView.
 * Google accepts it as a real browser, so "Continue with Google" can work inside the app.
 * Each card gets its own private storage (contextId), so two accounts never share logins.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GeckoViewerScreen(
    card: DashCard,
    siblings: List<DashCard>,
    onSwitch: (DashCard) -> Unit,
    onClose: () -> Unit,
    startUrl: String?,
    onSignedIn: () -> Unit,
    onExpired: () -> Unit,
) {
    val context = LocalContext.current
    val imeVisible = WindowInsets.isImeVisible
    var canGoBack by remember(card.id) { mutableStateOf(false) }
    var pageInfo by remember(card.id) { mutableStateOf("") }
    var loading by remember(card.id) { mutableStateOf(true) }
    var startError by remember(card.id) { mutableStateOf<String?>(null) }
    var lastUrl by remember(card.id) { mutableStateOf<String?>(null) }
    val onSignedInCb = rememberUpdatedState(onSignedIn)
    var geckoView by remember(card.id) { mutableStateOf<GeckoView?>(null) }
    var showPaste by remember { mutableStateOf(false) }
    var pasteText by remember { mutableStateOf("") }
    // The engine must exist before the view is created, otherwise GeckoView crashes while setting up.
    val engine = remember { rt(context) }
    val session = remember(card.id) {
        GeckoSession(
            GeckoSessionSettings.Builder()
                .contextId("hub")
                .usePrivateMode(false)
                .build()
        ).also { it.open(engine) }
    }
    DisposableEffect(card.id) {
        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(s: GeckoSession, url: String) { loading = true; pageInfo = Uri.parse(url).host ?: "" }
            override fun onPageStop(s: GeckoSession, success: Boolean) {
                loading = false
                // Dub and Framer send you to a login page until you are in, so landing anywhere else means signed in.
                val host = Uri.parse(card.url).host ?: ""
                val auto = host == "app.dub.co" || host.endsWith("framer.com")
                if (success && auto && card.status != Status.SIGNED_IN && pageInfo == host && !looksLikeLogin(lastUrl)) onSignedInCb.value()
            }
        }
        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onCanGoBack(s: GeckoSession, can: Boolean) { canGoBack = can }
            override fun onLocationChange(s: GeckoSession, url: String?, perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>, hasUserGesture: Boolean) {
                lastUrl = url
                pageInfo = Uri.parse(url ?: "").host ?: ""
            }
        }
        try {
            session.loadUri(startUrl ?: card.url)
        } catch (t: Throwable) {
            startError = (t.toString() + "\nCause: " + t.cause).take(1500)
            loading = false
        }
        onDispose { session.close() }
    }
    // Keep a fresh picture of the dashboard for the Home card. Skips login pages.
    LaunchedEffect(card.id) {
        while (true) {
            kotlinx.coroutines.delay(4000)
            val v = geckoView ?: continue
            if (loading || looksLikeLogin(lastUrl) || startError != null) continue
            runCatching {
                v.capturePixels().accept { bmp ->
                    if (bmp != null) Thread {
                        runCatching {
                            val w = 720
                            val scaled = android.graphics.Bitmap.createScaledBitmap(bmp, w, (bmp.height * w / bmp.width.coerceAtLeast(1)).coerceAtLeast(1), true)
                            snapFile(context, card.id).outputStream().use { scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 70, it) }
                        }
                    }.start()
                }
            }
        }
    }
    var lastStart by remember(card.id) { mutableStateOf(startUrl) }
    LaunchedEffect(startUrl) { if (startUrl != null && startUrl != lastStart) { session.loadUri(startUrl); lastStart = startUrl } }
    BackHandler { if (canGoBack) session.goBack() else onClose() }

    fun pasteLink() {
        val cm = context.getSystemService(ClipboardManager::class.java)
        val raw = runCatching { cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString() }.getOrNull()
        val link = extractLink(raw)
        if (link != null) {
            Toast.makeText(context, "Opening link from ${Uri.parse(link).host}", Toast.LENGTH_SHORT).show()
            session.loadUri(link)
        } else { pasteText = ""; showPaste = true }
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
        if (siblings.isNotEmpty() && !imeVisible) {
            LazyRow(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(siblings) { s ->
                    AssistChip(onClick = { onSwitch(s) }, label = { Text("${s.site} · ${s.account}") }, modifier = Modifier.height(44.dp))
                }
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (startError != null) {
            Text("Browser engine failed to start:\n$startError", fontSize = 12.sp, color = Muted, modifier = Modifier.weight(1f).padding(16.dp))
        } else AndroidView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            factory = { ctx -> GeckoView(ctx).also { v -> geckoView = v; try { v.setSession(session) } catch (t: Throwable) { startError = (t.toString() + "\nCause: " + t.cause).take(1500) } } },
        )
        if (!imeVisible) {
            if (pageInfo.isNotBlank()) Text("Page: $pageInfo", fontSize = 12.sp, color = Muted, maxLines = 1, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
            Row(Modifier.fillMaxWidth().background(Color.White).border(1.dp, Line).height(64.dp)) {
                NavItem(Icons.Default.Home, "Home", false, onClose)
                NavItem(Icons.Default.Refresh, "Reload", false) { session.reload() }
                NavItem(Icons.Default.Edit, "Paste link", false) { pasteLink() }
                NavItem(Icons.Default.Check, "Signed in", true, onSignedIn)
            }
        }
    }
    if (showPaste) {
        AlertDialog(
            onDismissRequest = { showPaste = false },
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
                    if (l != null) { showPaste = false; session.loadUri(l) }
                    else Toast.makeText(context, "That doesn't look like a link.", Toast.LENGTH_SHORT).show()
                }) { Text("Open") }
            },
            dismissButton = { TextButton(onClick = { showPaste = false }) { Text("Cancel") } },
        )
    }
}
