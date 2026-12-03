package com.mehul.dashhub

import android.content.Context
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
