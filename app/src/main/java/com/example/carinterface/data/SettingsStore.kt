package com.example.carinterface.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Ajustes do app guardados num SQLite local (painel.db).
 *
 * Cada pessoa digita as próprias chaves na tela de Ajustes; nada fica no código.
 * As chaves são cifradas com AES-GCM usando uma chave do Android Keystore, que
 * nunca sai do aparelho. Assim, mesmo quem copiar o arquivo .db não consegue ler.
 */
class SettingsStore(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "painel.db", null, 1) {

    companion object {
        /** Campos que são chaves de API (guardados cifrados). */
        val SECRET_KEYS = setOf("gemini", "casa", "trabalho", "sp_refresh", "sp_access", "sp_verifier", "places", "visits", "history")

        private const val ALIAS = "painel_settings_key"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE settings (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL, secret INTEGER NOT NULL DEFAULT 0)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun getString(key: String, default: String = ""): String {
        readableDatabase.rawQuery("SELECT value, secret FROM settings WHERE key = ?", arrayOf(key)).use { c ->
            if (!c.moveToFirst()) return default
            val raw = c.getString(0)
            return if (c.getInt(1) == 1) decrypt(raw) ?: default else raw
        }
    }

    fun putString(key: String, value: String) {
        val secret = key in SECRET_KEYS
        if (value.isEmpty()) {
            writableDatabase.delete("settings", "key = ?", arrayOf(key))
            return
        }
        val row = ContentValues().apply {
            put("key", key)
            put("value", if (secret) encrypt(value) else value)
            put("secret", if (secret) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("settings", null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getBoolean(key: String, default: Boolean): Boolean =
        getString(key, "").let { if (it.isEmpty()) default else it == "1" }

    fun putBoolean(key: String, value: Boolean) = putString(key, if (value) "1" else "0")

    /** Grava vários campos de uma vez (botão "Salvar ajustes"). */
    fun putAll(values: Map<String, String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            values.forEach { (k, v) -> putString(k, v) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /* ---------- cifragem com o Android Keystore ---------- */

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val data = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv + data, Base64.NO_WRAP)
    }

    /** Devolve null se não der para abrir (ex.: dado veio de outro aparelho). */
    private fun decrypt(stored: String): String? = try {
        val bytes = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, bytes, 0, 12))
        String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
    } catch (_: Exception) {
        null
    }
}
