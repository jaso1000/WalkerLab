package com.jaso1000.walkerlab.data

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Backup codes: everything in one profile, locked with a passphrase. The format is shared with the web
 * version, so a code made in one opens in the other. Codes from before v2 had no check that they were
 * whole, and are only read.
 */
object Backup {
    private const val NOT_ONE = "That doesn’t look like a WalkerLab backup code."
    private const val WRONG = "Wrong passphrase, or the code is damaged."
    const val SHORTEST = 8

    private fun hmac(key: ByteArray, m: ByteArray) = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(m) }
    /** PBKDF2-SHA256, one block (32 bytes). Written out because Android 7 has no SHA-256 one of its own. */
    private fun stretch(pass: String, salt: ByteArray, times: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(pass.toByteArray(), "HmacSHA256")) }
        var u = mac.doFinal(salt + byteArrayOf(0, 0, 0, 1))
        val out = u.copyOf()
        repeat(times - 1) { u = mac.doFinal(u); for (i in out.indices) out[i] = (out[i].toInt() xor u[i].toInt()).toByte() }
        return out
    }
    private fun aes(mode: Int, key: ByteArray, iv: ByteArray, data: ByteArray) = Cipher.getInstance("AES/CBC/PKCS5Padding").run { init(mode, SecretKeySpec(key, "AES"), IvParameterSpec(iv)); doFinal(data) }
    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
    private fun String.unhex(): ByteArray { if (length % 2 != 0) throw ApiError(NOT_ONE); return runCatching { chunked(2).map { it.toInt(16).toByte() }.toByteArray() }.getOrElse { throw ApiError(NOT_ONE) } }

    fun lock(pass: String, text: String, salt: ByteArray = random(), iv: ByteArray = random(), times: Int = 50_000): String {
        val master = stretch(pass, salt, times)
        val c = Base64.encodeToString(aes(Cipher.ENCRYPT_MODE, hmac(master, "walkerlab-backup-v2-enc".toByteArray()), iv, text.toByteArray()), Base64.NO_WRAP)
        val mac = hmac(hmac(master, "walkerlab-backup-v2-mac".toByteArray()), "v2|$times|${salt.hex()}|${iv.hex()}|$c".toByteArray()).hex()
        return obj("v" to 2, "iter" to times, "salt" to salt.hex(), "iv" to iv.hex(), "ciphertext" to c, "mac" to mac).toString()
    }
    private fun random() = ByteArray(16).also { SecureRandom().nextBytes(it) }

    fun unlock(pass: String, code: String): J {
        val e = parse(code.trim()) as? J ?: throw ApiError(NOT_ONE)
        val salt = e.str("salt") ?: throw ApiError(NOT_ONE); val iv = e.str("iv") ?: throw ApiError(NOT_ONE); val c = e.str("ciphertext") ?: throw ApiError(NOT_ONE)
        val key = when (e.int("v")) {
            1 -> stretch(pass, salt.unhex(), 10_000)
            2 -> {
                // Held to sensible limits, so a made-up code can't skip the work or hang the app.
                val times = e.int("iter")?.takeIf { it in 10_000..1_000_000 } ?: throw ApiError(NOT_ONE)
                val master = stretch(pass, salt.unhex(), times)
                val mac = hmac(hmac(master, "walkerlab-backup-v2-mac".toByteArray()), "v2|$times|$salt|$iv|$c".toByteArray())
                if (!MessageDigest.isEqual(mac, (e.str("mac") ?: throw ApiError(NOT_ONE)).unhex())) throw ApiError(WRONG)
                hmac(master, "walkerlab-backup-v2-enc".toByteArray())
            }
            else -> throw ApiError(NOT_ONE)
        }
        return runCatching { parse(aes(Cipher.DECRYPT_MODE, key, iv.unhex(), Base64.decode(c, Base64.DEFAULT)).decodeToString()) as J }.getOrElse { throw ApiError(WRONG) }
    }
}

/** The profile in use as a backup code. Signed in to a server the keys never come here, so that's done on its web page. */
suspend fun AppState.backup(pass: String): String {
    if (server.value != null) throw ApiError("Your API keys stay on your WalkerLab server, so make the backup from its web page.")
    val s = setup.value
    val all = obj(
        "v" to 1, "profileName" to s.profile.name,
        "servers" to s.configs.mapValues { (_, c) -> some("baseUrl" to c.baseUrl, "apiKey" to c.apiKey, "username" to c.username, "password" to c.password, "trustedCertFingerprint" to c.trustedCertFingerprint) },
        "sectionNames" to s.names, "serviceEnabled" to s.enabled, "startupScreen" to s.startup,
    )
    return withContext(Dispatchers.Default) { Backup.lock(pass, all.toString()) }
}

/** Puts a backup into a new profile and changes to it. Returns its name. */
suspend fun AppState.restore(code: String, pass: String): String {
    val b = withContext(Dispatchers.Default) { Backup.unlock(pass, code) }
    val name = b.str("profileName") ?: "Restored profile"
    val id = addProfile(name)
    (b.at("servers") as? J).orEmpty().forEach { (n, c) ->
        if (SERVICES.any { it.name == n } && c is J) saveConfig(n, ServiceConfig(c.str("baseUrl") ?: "", c.str("apiKey") ?: "", c.str("username"), c.str("password"), c.str("trustedCertFingerprint")), id)
    }
    saveNames((b.at("sectionNames") as? J).orEmpty().keys.mapNotNull { k -> b.at("sectionNames").str(k)?.let { k to it } }.toMap(), id)
    saveEnabled((b.at("serviceEnabled") as? J).orEmpty().keys.associateWith { b.at("serviceEnabled").yes(it) }, id)
    b.str("startupScreen")?.takeIf { it in DEFAULT_ORDER }?.let { saveStartup(it, id) }
    switchTo(id)
    return name
}
