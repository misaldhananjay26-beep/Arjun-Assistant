package com.arjunaenterprises.arjuna

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Arjuna settings. The user's own free API key is encrypted with a key that
 * never leaves the Android KeyStore, and is only ever sent to the provider
 * the user picked. Nothing is uploaded to Arjuna Enterprises — there is no
 * Arjuna server at all.
 */
object Prefs {
    private const val FILE = "arjuna_prefs"
    private const val KEY_ALIAS = "arjuna_api_key"

    // Brain ids
    const val BRAIN_OFFLINE = "offline"
    const val BRAIN_GEMINI = "gemini"
    const val BRAIN_GROQ = "groq"
    const val BRAIN_OPENROUTER = "openrouter"
    const val BRAIN_CUSTOM = "custom"

    fun brain(ctx: Context): String =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString("brain", BRAIN_OFFLINE) ?: BRAIN_OFFLINE

    fun setBrain(ctx: Context, brain: String) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("brain", brain).apply()
    }

    fun language(ctx: Context): String =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString("language", "en-IN") ?: "en-IN"

    fun setLanguage(ctx: Context, lang: String) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("language", lang).apply()
    }

    fun model(ctx: Context, brain: String): String {
        val saved = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString("model_$brain", null)
        if (!saved.isNullOrBlank()) return saved
        return defaultModel(brain)
    }

    fun setModel(ctx: Context, brain: String, model: String) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("model_$brain", model.trim()).apply()
    }

    fun defaultModel(brain: String): String = when (brain) {
        // Free-tier defaults (checked Dec 2026). Model names rotate on free
        // tiers, so the model field in the app is editable on purpose.
        BRAIN_GEMINI -> "gemini-flash-lite-latest"
        BRAIN_GROQ -> "qwen/qwen3.8-27b"
        BRAIN_OPENROUTER -> "google/gemma-4-31b-it:free"
        BRAIN_CUSTOM -> "llava"
        else -> ""
    }

    fun customBaseUrl(ctx: Context): String =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString("custom_base_url", "http://192.168.1.10:11434/v1")
            ?: "http://192.168.1.10:11434/v1"

    fun setCustomBaseUrl(ctx: Context, url: String) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("custom_base_url", url.trim()).apply()
    }

    // Voice (audible) settings
    fun voiceRate(ctx: Context): Float =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getFloat("voice_rate", 1.05f)
    fun setVoiceRate(ctx: Context, v: Float) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putFloat("voice_rate", v).apply()
    }
    fun voicePitch(ctx: Context): Float =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getFloat("voice_pitch", 1.0f)
    fun setVoicePitch(ctx: Context, v: Float) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putFloat("voice_pitch", v).apply()
    }
    fun earcons(ctx: Context): Boolean =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getBoolean("earcons", false)
    fun setEarcons(ctx: Context, v: Boolean) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putBoolean("earcons", v).apply()
    }

    // Command history (recent first, max 12) — replay from the app.
    fun history(ctx: Context): List<String> =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString("history", "")!!.split("\n")
            .filter { it.isNotBlank() }
    fun addHistory(ctx: Context, command: String) {
        val items = (listOf(command.trim()) + history(ctx))
            .distinct().take(12)
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("history", items.joinToString("\n")).apply()
    }

    // Voice notes, stored only on this phone.
    fun notes(ctx: Context): List<String> =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString("notes", "")!!.split("\n")
            .filter { it.isNotBlank() }
    fun addNote(ctx: Context, note: String) {
        val items = notes(ctx) + note.trim()
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("notes", items.joinToString("\n")).apply()
    }
    fun clearNotes(ctx: Context) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .remove("notes").apply()
    }

    // Wake word "Arjuna": ON by default (Misal, 2026-12-23:
    // "It should be on whenever I will say Arjuna"). Clear toggle
    // in the app; mic listening costs battery, stated in UI.
    fun wakeWordEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getBoolean("wake_word_enabled", true)
    fun setWakeWordEnabled(ctx: Context, v: Boolean) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putBoolean("wake_word_enabled", v).apply()
    }

    fun floatingOrb(ctx: Context): Boolean =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getBoolean("floating_orb", true)
    fun setFloatingOrb(ctx: Context, v: Boolean) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putBoolean("floating_orb", v).apply()
    }
    fun replyAfterCommand(ctx: Context): Boolean =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getBoolean("reply_after_command", false)
    fun setReplyAfterCommand(ctx: Context, v: Boolean) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putBoolean("reply_after_command", v).apply()
    }
    fun realisticVoice(ctx: Context): Boolean =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getBoolean("realistic_voice", true)
    fun setRealisticVoice(ctx: Context, v: Boolean) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putBoolean("realistic_voice", v).apply()
    }
    fun ttsVoice(ctx: Context): String =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString("tts_voice", "Charon") ?: "Charon"
    fun setTtsVoice(ctx: Context, v: String) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("tts_voice", v).apply()
    }

    fun hasApiKey(ctx: Context, brain: String): Boolean =
        !ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString("key_$brain", null).isNullOrBlank()

    fun saveApiKey(ctx: Context, brain: String, plain: String) {
        val prefs = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        if (plain.isBlank()) {
            prefs.edit().remove("key_$brain").apply()
            return
        }
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val iv = cipher.iv
            val data = cipher.doFinal(plain.trim().toByteArray(Charsets.UTF_8))
            val packed = Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
                Base64.encodeToString(data, Base64.NO_WRAP)
            prefs.edit().putString("key_$brain", packed).apply()
        } catch (e: Exception) {
            // Never fall back to storing a key in plain text.
            prefs.edit().remove("key_$brain").apply()
        }
    }

    fun apiKey(ctx: Context, brain: String): String? {
        val packed = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString("key_$brain", null) ?: return null
        return try {
            val parts = packed.split(":", limit = 2)
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val data = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let {
            return it.secretKey
        }
        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }
}
