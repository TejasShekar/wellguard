package com.wellguard.data

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

data class AppConfig(
  val packageName: String,
  val appName: String,
  val useWindowMinutes: Double,
  val freezeWindowMinutes: Double,
  val createdAt: Long,
  val updatedAt: Long,
  /** See [com.wellguard.services.CycleState.openLimit]. */
  val openLimit: Int = 0,
) {

  fun toJsonObject(): JSONObject = JSONObject().apply {
    put("packageName", packageName)
    put("appName", appName)
    put("useWindowMinutes", useWindowMinutes)
    put("freezeWindowMinutes", freezeWindowMinutes)
    put("createdAt", createdAt)
    put("updatedAt", updatedAt)
    put("openLimit", openLimit)
  }

  companion object {
    fun fromJsonObject(obj: JSONObject): AppConfig = AppConfig(
      packageName = obj.getString("packageName"),
      appName = obj.getString("appName"),
      useWindowMinutes = obj.getDouble("useWindowMinutes"),
      freezeWindowMinutes = obj.getDouble("freezeWindowMinutes"),
      createdAt = obj.getLong("createdAt"),
      updatedAt = obj.getLong("updatedAt"),
      openLimit = obj.optInt("openLimit", 0),
    )

    /** Reads each entry on its own, so one damaged entry cannot hide (and later erase) the others. */
    fun listFromJson(raw: String, onDamaged: (Throwable) -> Unit = {}): List<AppConfig> {
      val arr = runCatching { JSONArray(raw) }.onFailure(onDamaged).getOrNull() ?: return emptyList()
      return (0 until arr.length()).mapNotNull { i ->
        runCatching { fromJsonObject(arr.getJSONObject(i)) }.onFailure(onDamaged).getOrNull()
      }
    }
  }
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
  name = "wellguard-config",
)

class AppConfigStore(context: Context) {

  private val store = context.applicationContext.dataStore

  private val key = stringPreferencesKey("configs")

  fun observeConfigs(): Flow<List<AppConfig>> = store.data
    .catch { e ->
      if (e is IOException) {
        emit(androidx.datastore.preferences.core.emptyPreferences())
      } else {
        throw e
      }
    }
    .map { prefs -> readConfigs(prefs) }

  suspend fun upsert(
    packageName: String,
    appName: String,
    useWindowMinutes: Double,
    freezeWindowMinutes: Double,
    openLimit: Int = 0,
  ) {
    store.edit { prefs ->
      val now = System.currentTimeMillis()
      val existing = readConfigs(prefs).associateBy { it.packageName }
      val createdAt = existing[packageName]?.createdAt ?: now
      val updated = existing.values.filter { it.packageName != packageName } +
        AppConfig(packageName, appName, useWindowMinutes, freezeWindowMinutes, createdAt, now, openLimit)
      writeConfigs(prefs, updated)
    }
  }

  suspend fun remove(packageName: String) {
    store.edit { prefs ->
      val updated = readConfigs(prefs).filter { it.packageName != packageName }
      writeConfigs(prefs, updated)
    }
  }

  private fun readConfigs(prefs: Preferences): List<AppConfig> {
    val raw = prefs[key] ?: return emptyList()
    return AppConfig.listFromJson(raw) { Log.e(TAG, "damaged guard config skipped: ${it.message}") }
  }

  private fun writeConfigs(prefs: MutablePreferences, configs: List<AppConfig>) {
    val arr = JSONArray()
    configs.forEach { arr.put(it.toJsonObject()) }
    prefs[key] = arr.toString()
  }

  private companion object {
    const val TAG = "WellGuardConfig"
  }
}
