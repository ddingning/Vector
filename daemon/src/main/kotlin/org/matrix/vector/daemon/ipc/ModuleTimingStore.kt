package org.matrix.vector.daemon.ipc

import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory per-module load/hook timing aggregates, filled by oneway reports from injected
 * processes. Nothing is computed on a background thread; the manager asks only when a module page is
 * opened. Kept in memory so ordinary app launches do not cause SQLite writes.
 */
object ModuleTimingStore {
  private class Aggregate(
      var samples: Int = 0,
      var sumLoadNanos: Long = 0,
      var sumHookNanos: Long = 0,
      var lastLoadNanos: Long = 0,
      var lastHookNanos: Long = 0,
      var hookCount: Int = 0,
  )

  private val entries = ConcurrentHashMap<String, Aggregate>()

  fun record(packageName: String, loadNanos: Long, hookNanos: Long, hookCount: Int) {
    val load = loadNanos.coerceAtLeast(0)
    val hook = hookNanos.coerceAtLeast(0)
    entries.compute(packageName) { _, previous ->
      val aggregate = previous ?: Aggregate()
      synchronized(aggregate) {
        aggregate.samples++
        aggregate.sumLoadNanos += load
        aggregate.sumHookNanos += hook
        aggregate.lastLoadNanos = load
        aggregate.lastHookNanos = hook
        aggregate.hookCount = hookCount.coerceAtLeast(0)
      }
      aggregate
    }
  }

  fun summary(packageName: String): String? {
    val aggregate = entries[packageName] ?: return null
    synchronized(aggregate) {
      return "${aggregate.samples}|${aggregate.sumLoadNanos}|${aggregate.sumHookNanos}|" +
          "${aggregate.lastLoadNanos}|${aggregate.lastHookNanos}|${aggregate.hookCount}"
    }
  }
}
