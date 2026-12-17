package org.matrix.vector.daemon.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import org.apache.commons.lang3.SerializationUtilsX
import org.matrix.vector.daemon.BuildConfig

private const val TAG = "VectorPreferenceStore"

object PreferenceStore {

  fun getModulePrefs(
      packageName: String,
      userId: Int,
      group: String,
      db: SQLiteDatabase = ModuleDatabase.dbHelper.readableDatabase
  ): Map<String, Any> {
    val result = mutableMapOf<String, Any>()

    db.query(
            "configs",
            arrayOf("`key`", "data"),
            "module_pkg_name = ? AND user_id = ? AND `group` = ?",
            arrayOf(packageName, userId.toString(), group),
            null,
            null,
            null)
        .use { cursor ->
          while (cursor.moveToNext()) {
            val key = cursor.getString(0)
            val blob = cursor.getBlob(1)
            val obj = SerializationUtilsX.deserialize<Any>(blob)
            if (obj != null) result[key] = obj
          }
        }
    return result
  }

  fun updateModulePref(moduleName: String, userId: Int, group: String, key: String, value: Any?) {
    updateModulePrefs(moduleName, userId, group, mapOf(key to value))
  }

  fun updateModulePrefs(moduleName: String, userId: Int, group: String, diff: Map<String, Any?>) {
    val db = ModuleDatabase.dbHelper.writableDatabase
    db.beginTransaction()
    try {
      for ((key, value) in diff) {
        if (value is java.io.Serializable) {
          val values =
              ContentValues().apply {
                put("`group`", group)
                put("`key`", key)
                put("data", SerializationUtilsX.serialize(value))
                put("module_pkg_name", moduleName)
                put("user_id", userId.toString())
              }
          db.insertWithOnConflict("configs", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        } else {
          db.delete(
              "configs",
              "module_pkg_name=? AND user_id=? AND `group`=? AND `key`=?",
              arrayOf(moduleName, userId.toString(), group, key))
        }
      }
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
  }

  fun deleteModulePrefs(moduleName: String, userId: Int? = null, group: String? = null) {
    val db = ModuleDatabase.dbHelper.writableDatabase
    val whereClause = StringBuilder("module_pkg_name = ?")
    val whereArgs = mutableListOf(moduleName)

    if (userId != null) {
      whereClause.append(" AND user_id = ?")
      whereArgs.add(userId.toString())
    }

    if (group != null) {
      whereClause.append(" AND `group` = ?")
      whereArgs.add(group)
    }

    db.delete("configs", whereClause.toString(), whereArgs.toTypedArray())
  }

  private fun getConfig(key: String, default: Boolean): Boolean =
      (getModulePrefs("lspd", 0, "config")[key] as? Boolean) ?: default

  fun isStatusNotificationEnabled(): Boolean =
      getConfig("enable_status_notification", true)

  fun setStatusNotification(enabled: Boolean) =
      updateModulePref("lspd", 0, "config", "enable_status_notification", enabled)

  fun isVerboseLogEnabled(): Boolean = getConfig("enable_verbose_log", false)

  fun setVerboseLog(enabled: Boolean) =
      updateModulePref("lspd", 0, "config", "enable_verbose_log", enabled)

  /** Release builds default to obfuscation, debug builds default to readable names. */
  fun isDexObfuscationEnabled(): Boolean =
      getConfig("enable_dex_obfuscation", !BuildConfig.DEBUG)

  fun setDexObfuscation(enabled: Boolean) =
      updateModulePref("lspd", 0, "config", "enable_dex_obfuscation", enabled)

  fun isSafeModeEnabled(): Boolean = getConfig("enable_safe_mode", false)

  fun setSafeModeEnabled(enabled: Boolean) =
      updateModulePref("lspd", 0, "config", "enable_safe_mode", enabled)

  private fun readStringSet(key: String): Set<String> =
      (getModulePrefs("lspd", 0, "config")[key] as? Set<*>)?.filterIsInstance<String>()?.toSet()
          ?: emptySet()

  private fun writeStringSet(key: String, values: Set<String>) =
      updateModulePref("lspd", 0, "config", key, LinkedHashSet(values))

  fun getSafeModeDisabledApps(): Set<String> = readStringSet("safe_mode_disabled")
  fun setSafeModeDisabledApps(apps: Set<String>) = writeStringSet("safe_mode_disabled", apps)

  fun getBlockedScopeRequests(): Set<String> = readStringSet("scope_request_blocked")
  fun setBlockedScopeRequests(packages: Set<String>) =
      writeStringSet("scope_request_blocked", packages)

  fun unblockScopeRequest(packageName: String): Boolean {
    val blocked = getBlockedScopeRequests()
    if (packageName !in blocked) return false
    setBlockedScopeRequests(blocked - packageName)
    return true
  }

  fun isScopeRequestBlocked(pkg: String): Boolean = pkg in getBlockedScopeRequests()
}
