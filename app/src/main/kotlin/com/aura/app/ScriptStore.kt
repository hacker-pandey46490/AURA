package com.aura.app

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import org.json.JSONArray
import org.json.JSONObject

data class SavedScript(val name: String, val script: String)

/** Saved task scripts, stored encrypted on the phone (scripts may contain text the user typed). */
class ScriptStore(context: Context) {
    private val prefs by lazy {
        EncryptedSharedPreferences.create(
            "aura_scripts",
            MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC),
            context.applicationContext,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    fun list(): List<SavedScript> = try {
        val array = JSONArray(prefs.getString("items", "[]") ?: "[]")
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            SavedScript(o.getString("name"), o.getString("script"))
        }
    } catch (e: Exception) {
        emptyList()
    }

    /** Saves under [name]; an existing script with the same name is replaced. Returns false on failure. */
    fun save(name: String, script: String): Boolean {
        val clean = name.trim().take(60)
        if (clean.isEmpty() || script.isBlank() || script.length > MAX_SCRIPT_CHARS) return false
        val items = list().filterNot { it.name.equals(clean, ignoreCase = true) } + SavedScript(clean, script)
        return write(items.takeLast(MAX_ITEMS))
    }

    fun delete(name: String): Boolean = write(list().filterNot { it.name == name })

    private fun write(items: List<SavedScript>): Boolean = try {
        val array = JSONArray()
        items.forEach { array.put(JSONObject().put("name", it.name).put("script", it.script)) }
        prefs.edit().putString("items", array.toString()).apply()
        true
    } catch (e: Exception) {
        false
    }

    companion object {
        const val MAX_ITEMS = 50
        const val MAX_SCRIPT_CHARS = 20_000
    }
}
