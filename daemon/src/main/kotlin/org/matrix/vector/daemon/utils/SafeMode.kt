package org.matrix.vector.daemon.utils

import android.os.SystemClock
import android.util.Log
import java.util.ArrayDeque
import java.util.HashMap
import org.matrix.vector.daemon.data.PreferenceStore
import org.matrix.vector.daemon.system.PER_USER_RANGE

/**
 * Automatic crash safe mode. Disabled by default and entirely event-driven: there is no timer or
 * background task, only one binder callback from a process that is already crashing and a fast
 * lookup on the process-injection path.
 */
object SafeMode {
  private const val TAG = "VectorSafeMode"
  private const val CRASH_WINDOW_MS = 60_000L
  private const val CRASH_THRESHOLD = 3

  private val lock = Any()
  private val recent = HashMap<String, ArrayDeque<Long>>()

  fun isEnabled(): Boolean = runCatching { PreferenceStore.isSafeModeEnabled() }.getOrDefault(false)

  fun onCrash(processName: String, uid: Int) {
    if (!isEnabled()) return
    val packageName = processName.substringBefore(':')
    if (
        packageName.isBlank() ||
            processName == "system" ||
            processName == "system_server" ||
            packageName == "android"
    ) {
      return
    }
    val key = "$packageName:${uid / PER_USER_RANGE}"
    val now = SystemClock.elapsedRealtime()
    synchronized(lock) {
      val queue = recent.getOrPut(key) { ArrayDeque() }
      while (queue.isNotEmpty() && now - (queue.peekFirst() ?: now) > CRASH_WINDOW_MS) {
        queue.removeFirst()
      }
      queue.addLast(now)
      if (queue.size < CRASH_THRESHOLD) return
      recent.remove(key)
    }
    runCatching {
          val disabled = PreferenceStore.getSafeModeDisabledApps()
          if (key !in disabled) {
            PreferenceStore.setSafeModeDisabledApps(disabled + key)
            Log.w(TAG, "Safe mode disabled module injection for $key after $CRASH_THRESHOLD crashes")
          }
        }
        .onFailure { Log.e(TAG, "Failed to persist safe-mode suppression for $key", it) }
  }

  fun isSuppressed(processName: String, uid: Int): Boolean {
    if (!isEnabled()) return false
    val packageName = processName.substringBefore(':')
    if (packageName.isBlank()) return false
    val key = "$packageName:${uid / PER_USER_RANGE}"
    return runCatching { key in PreferenceStore.getSafeModeDisabledApps() }.getOrDefault(false)
  }

  fun setEnabled(enabled: Boolean) {
    PreferenceStore.setSafeModeEnabled(enabled)
    if (!enabled) {
      runCatching { PreferenceStore.setSafeModeDisabledApps(emptySet()) }
      synchronized(lock) { recent.clear() }
    }
  }

  fun disabledApps(): List<String> =
      runCatching { PreferenceStore.getSafeModeDisabledApps().sorted() }.getOrDefault(emptyList())

  fun clear(app: String): Boolean {
    val current = runCatching { PreferenceStore.getSafeModeDisabledApps() }.getOrDefault(emptySet())
    if (app !in current) return false
    PreferenceStore.setSafeModeDisabledApps(current - app)
    synchronized(lock) { recent.remove(app) }
    return true
  }
}
