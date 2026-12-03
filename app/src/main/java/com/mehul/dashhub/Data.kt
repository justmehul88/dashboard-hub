package com.mehul.dashhub

import android.content.Context
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class Status { NEW, SIGNED_IN, EXPIRED }

data class DashCard(
    val id: String,
    val site: String,
    val account: String,
    val url: String,
    val status: Status = Status.NEW,
)

fun newCard(site: String, account: String, url: String) =
    DashCard(UUID.randomUUID().toString().replace("-", ""), site.trim(), account.trim(), normalizeUrl(url))

fun normalizeUrl(raw: String): String {
    val u = raw.trim()
    return if (u.startsWith("http://") || u.startsWith("https://")) u else "https://$u"
}

class CardStore(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("cards", Context.MODE_PRIVATE)

    fun load(): List<DashCard> {
        val arr = JSONArray(prefs.getString("list", "[]"))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            DashCard(
                o.getString("id"), o.getString("site"), o.getString("account"), o.getString("url"),
                runCatching { Status.valueOf(o.optString("status", "NEW")) }.getOrDefault(Status.NEW),
            )
        }
    }

    fun save(list: List<DashCard>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("site", it.site).put("account", it.account).put("url", it.url).put("status", it.status.name))
        }
        prefs.edit().putString("list", arr.toString()).apply()
    }
}

class AppSettings(ctx: Context) {
    private val p = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    var googleLogin: Boolean
        get() = p.getBoolean("google", false)
        set(v) = p.edit().putBoolean("google", v).apply()
    var blockScreens: Boolean
        get() = p.getBoolean("shots", false)
        set(v) = p.edit().putBoolean("shots", v).apply()
    var lockEnabled: Boolean
        get() = p.getBoolean("lock", false)
        set(v) = p.edit().putBoolean("lock", v).apply()
    var lockDelaySec: Int
        get() = p.getInt("delay", 60)
        set(v) = p.edit().putInt("delay", v).apply()
}

/** Deletes the saved login (cookies, storage) of one card. */
fun clearSession(card: DashCard) {
    runCatching {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            ProfileStore.getInstance().deleteProfile("acct_${card.id}")
        }
    }
}

/** The app shows exactly three cards: Dub, Craftwork and Framer. Existing logins on those cards are kept. */
fun CardStore.loadTwo(): List<DashCard> {
    val old = load()
    val dub = old.firstOrNull { it.site.equals("dub", true) } ?: DashCard("dub", "Dub", "Account A", "https://app.dub.co")
    val cw = old.firstOrNull { it.site.equals("craftwork", true) } ?: DashCard("craftwork", "Craftwork", "Account A", "https://craftwork.design")
    val fr = old.firstOrNull { it.site.equals("framer", true) } ?: DashCard("framer", "Framer", "Account A", "https://framer.com/projects")
    val keep = setOf(dub.id, cw.id, fr.id)
    old.filter { it.id !in keep }.forEach { clearSession(it) }
    val list = listOf(dub, cw, fr)
    if (list != old) save(list)
    return list
}
