package com.jaso1000.walkerlab.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import org.json.JSONObject
import java.security.KeyStore
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * What's saved on the device. Both halves are the very files the React Native app used (AsyncStorage's
 * database and expo-secure-store's encrypted preferences), under the same names, so updating to this app
 * keeps every profile and connection without copying anything.
 */
class Store(private val ctx: Context) {
    // ---- Plain settings (AsyncStorage) ----
    private val helper = object : SQLiteOpenHelper(ctx, "RKStorage", null, 1) {
        override fun onCreate(db: SQLiteDatabase) = db.execSQL("CREATE TABLE IF NOT EXISTS catalystLocalStorage (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
        override fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int) {}
        override fun onDowngrade(db: SQLiteDatabase, from: Int, to: Int) {}
    }
    private val writer = Executors.newSingleThreadExecutor()
    private val plain: ConcurrentHashMap<String, String> by lazy {
        ConcurrentHashMap<String, String>().also { m ->
            runCatching {
                helper.readableDatabase.rawQuery("SELECT key, value FROM catalystLocalStorage", null).use { c -> while (c.moveToNext()) if (!c.isNull(1)) m[c.getString(0)] = c.getString(1) }
            }.onFailure { Log.w("WalkerLab", "Couldn't read saved settings", it) }
        }
    }

    operator fun get(key: String): String? = plain[key]
    operator fun set(key: String, value: String?) {
        if (value == null) plain.remove(key) else plain[key] = value
        writer.execute {
            runCatching {
                if (value == null) helper.writableDatabase.delete("catalystLocalStorage", "key = ?", arrayOf(key))
                else helper.writableDatabase.execSQL("INSERT OR REPLACE INTO catalystLocalStorage (key, value) VALUES (?, ?)", arrayOf(key, value))
            }.onFailure { Log.w("WalkerLab", "Couldn't save $key", it) }
        }
    }
    inline fun <reified T> read(key: String): T? = this[key]?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() }
    inline fun <reified T> write(key: String, value: T) { this[key] = json.encodeToString(value) }

    // ---- Connections and API keys (expo-secure-store) ----
    private val prefs = ctx.getSharedPreferences("SecureStore", Context.MODE_PRIVATE)
    private val opened = ConcurrentHashMap<String, String>()

    fun secret(key: String): String? {
        opened[key]?.let { return it }
        val saved = prefs.getString("key_v1-$key", null) ?: prefs.getString(key, null) ?: return null
        return runCatching {
            val o = JSONObject(saved)
            val k = secretKey(o.optBoolean("usesKeystoreSuffix"), create = false) ?: return null
            val c = Cipher.getInstance(AES).apply { init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(o.getInt("tlen"), Base64.decode(o.getString("iv"), Base64.DEFAULT))) }
            String(c.doFinal(Base64.decode(o.getString("ct"), Base64.DEFAULT)))
        }.onFailure { Log.w("WalkerLab", "Couldn't open $key", it) }.getOrNull()?.also { opened[key] = it }
    }

    fun setSecret(key: String, value: String?) {
        if (value == null) { opened.remove(key); prefs.edit().remove("key_v1-$key").remove(key).commit(); return }
        val c = Cipher.getInstance(AES).apply { init(Cipher.ENCRYPT_MODE, secretKey(true, create = true)) }
        val ct = c.doFinal(value.toByteArray())
        val o = JSONObject().put("ct", Base64.encodeToString(ct, Base64.NO_WRAP)).put("iv", Base64.encodeToString(c.iv, Base64.NO_WRAP))
            .put("tlen", c.parameters.getParameterSpec(GCMParameterSpec::class.java).tLen).put("scheme", "aes")
            .put("usesKeystoreSuffix", true).put("keystoreAlias", "key_v1").put("requireAuthentication", false)
        prefs.edit().putString("key_v1-$key", o.toString()).remove(key).commit()
        opened[key] = value
    }

    companion object {
        private const val AES = "AES/GCM/NoPadding"
        /** Tests have no Android keystore. */
        var testKey: SecretKey? = null

        private fun secretKey(suffix: Boolean, create: Boolean): SecretKey? {
            testKey?.let { return it }
            val alias = "$AES:key_v1" + if (suffix) ":keystoreUnauthenticated" else ""
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
            if (!create) return null
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(
                    KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setKeySize(256)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build(),
                )
            }.generateKey()
        }
    }
}
