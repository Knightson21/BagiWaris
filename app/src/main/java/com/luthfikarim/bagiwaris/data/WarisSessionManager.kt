package com.luthfikarim.bagiwaris.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.luthfikarim.bagiwaris.domain.WarisInput
import java.util.UUID

data class SavedCalculation(
    val id: String = UUID.randomUUID().toString(),
    val timestampMillis: Long = System.currentTimeMillis(),
    val input: WarisInput
)

/**
 * Manages active wizard state ([WarisInput]) and persisted calculation history
 * using SharedPreferences + Gson so state survives navigation and app restarts.
 */
object WarisSessionManager {

    private const val PREF_NAME = "com.luthfikarim.bagiwaris.SESSION_PREFS"
    private const val KEY_DRAFT_INPUT = "draft_waris_input"
    private const val KEY_HISTORY = "saved_calculations_history"
    private const val MAX_HISTORY_ITEMS = 50

    private val gson = Gson()

    fun getDraft(context: Context): WarisInput {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_DRAFT_INPUT, null) ?: return WarisInput()
        return try {
            gson.fromJson(json, WarisInput::class.java) ?: WarisInput()
        } catch (_: Exception) {
            WarisInput()
        }
    }

    fun saveDraft(context: Context, input: WarisInput) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_DRAFT_INPUT, gson.toJson(input)).apply()
    }

    fun updateDraft(context: Context, transform: (WarisInput) -> WarisInput): WarisInput {
        val updated = transform(getDraft(context))
        saveDraft(context, updated)
        return updated
    }

    fun resetDraft(context: Context) {
        saveDraft(context, WarisInput())
    }

    fun getHistory(context: Context): List<SavedCalculation> {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<SavedCalculation>>() {}.type
            gson.fromJson<List<SavedCalculation>>(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveToHistory(context: Context, input: WarisInput): SavedCalculation {
        val current = getHistory(context).toMutableList()
        val entry = SavedCalculation(input = input)
        current.add(0, entry)
        val trimmed = if (current.size > MAX_HISTORY_ITEMS) current.take(MAX_HISTORY_ITEMS) else current
        persistHistory(context, trimmed)
        return entry
    }

    fun deleteFromHistory(context: Context, id: String) {
        val updated = getHistory(context).filterNot { it.id == id }
        persistHistory(context, updated)
    }

    fun clearHistory(context: Context) {
        persistHistory(context, emptyList())
    }

    private fun persistHistory(context: Context, list: List<SavedCalculation>) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_HISTORY, gson.toJson(list)).apply()
    }
}
