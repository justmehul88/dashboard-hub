package com.mehul.dashhub

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts API keys with a key that never leaves the Android Keystore. */
private object Vault {
    private const val ALIAS = "dashhub_api_key"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return gen.generateKey()
    }

    fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(c.iv + c.doFinal(plain.toByteArray()), Base64.NO_WRAP)
    }

    fun decrypt(s: String): String? = runCatching {
        val b = Base64.decode(s, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12))
        String(c.doFinal(b, 12, b.size - 12))
    }.getOrNull()
}

class KeyVault(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("keys", Context.MODE_PRIVATE)
    fun has(id: String) = prefs.contains(id)
    fun get(id: String): String? = prefs.getString(id, null)?.let { Vault.decrypt(it) }
    fun set(id: String, key: String) { prefs.edit().putString(id, Vault.encrypt(key)).apply() }
    fun remove(id: String) { prefs.edit().remove(id).apply() }
}

data class Stats(val clicks: Long, val bars: List<Int>, val at: Long, val leads: Long = 0, val sales: Long = 0, val revenueCents: Long = 0)

class StatsStore(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("stats", Context.MODE_PRIVATE)

    fun all(): Map<String, Stats> = prefs.all.keys.mapNotNull { id -> get(id)?.let { id to it } }.toMap()

    fun get(id: String): Stats? = runCatching {
        val o = JSONObject(prefs.getString(id, null) ?: return null)
        val a = o.getJSONArray("bars")
        Stats(o.getLong("clicks"), (0 until a.length()).map { a.getInt(it) }, o.getLong("at"), o.optLong("leads"), o.optLong("sales"), o.optLong("rev"))
    }.getOrNull()

    fun set(id: String, s: Stats) {
        val o = JSONObject().put("clicks", s.clicks).put("at", s.at).put("bars", JSONArray(s.bars)).put("leads", s.leads).put("sales", s.sales).put("rev", s.revenueCents)
        prefs.edit().putString(id, o.toString()).apply()
    }

    fun remove(id: String) { prefs.edit().remove(id).apply() }
}

class Live(ctx: Context) {
    val keys = KeyVault(ctx)
    val stats = StatsStore(ctx)
}

fun isDubCard(c: DashCard) = c.site.equals("dub", ignoreCase = true) || c.url.contains("dub.co")

object DubApi {
    /** Clicks for the last 7 days: total plus one small bar per day. Blocking, call off the main thread. */
    fun fetch(apiKey: String): Result<Stats> = try {
        val conn = URL("https://api.dub.co/analytics?event=clicks&groupBy=timeseries&interval=7d")
            .openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("Authorization", "Bearer $apiKey")
        conn.setRequestProperty("Accept", "application/json")
        val code = conn.responseCode
        when {
            code == 200 -> {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val arr = JSONArray(body)
                val counts = (0 until arr.length()).map {
                    val o = arr.getJSONObject(it)
                    if (o.has("clicks")) o.optLong("clicks") else o.optLong("count")
                }
                val max = (counts.maxOrNull() ?: 0L).coerceAtLeast(1L)
                val bars = counts.map { (4 + (it * 24 / max)).toInt() }
                var leads = 0L; var sales = 0L; var rev = 0L
                runCatching {
                    val c2 = URL("https://api.dub.co/analytics?event=composite&groupBy=count&interval=7d").openConnection() as HttpURLConnection
                    c2.connectTimeout = 10_000; c2.readTimeout = 15_000
                    c2.setRequestProperty("Authorization", "Bearer $apiKey"); c2.setRequestProperty("Accept", "application/json")
                    if (c2.responseCode == 200) {
                        val o = org.json.JSONObject(c2.inputStream.bufferedReader().use { it.readText() })
                        leads = o.optLong("leads"); sales = o.optLong("sales"); rev = o.optLong("saleAmount")
                    }
                }
                Result.success(Stats(counts.sum(), bars, System.currentTimeMillis(), leads, sales, rev))
            }
            code == 401 -> Result.failure(Exception("That key was rejected. Check it and try again."))
            code == 403 -> Result.failure(Exception("This key can't read analytics. Dub analytics needs a paid plan and a key with read access."))
            code == 429 -> Result.failure(Exception("Too many requests. Try again in a minute."))
            else -> Result.failure(Exception("Dub answered with an error ($code)."))
        }
    } catch (e: java.io.IOException) {
        Result.failure(Exception("Couldn't reach Dub. Check your connection."))
    } catch (e: org.json.JSONException) {
        Result.failure(Exception("Dub sent something unexpected."))
    }
}
