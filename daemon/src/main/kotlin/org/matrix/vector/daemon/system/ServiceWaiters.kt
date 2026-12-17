package org.matrix.vector.daemon.system

import android.os.Build
import android.os.IBinder
import android.os.IServiceCallback
import android.os.ServiceManager
import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking

private const val TAG = "VectorServiceWaiters"

/**
 * Event-driven waits for servicemanager registrations.
 *
 * Replaces the old 1 Hz polling loops that waited for core Android services and for the
 * system_server bridge. On Android R+ the wait is a `registerForNotifications` callback plus a
 * recheck to close the check/register race; older releases fall back to polling because
 * `IServiceManager.registerForNotifications` did not exist there.
 */
object ServiceWaiters {
  private class Registrations {
    val lock = Any()
    @Volatile var callback: IServiceCallback.Stub? = null
    val pending = CopyOnWriteArrayList<CompletableDeferred<IBinder>>()
  }

  private val registered = ConcurrentHashMap<String, Registrations>()

  /** Blocks until [name] is registered (and is alive, when the platform reports that), returning it. */
  fun await(name: String, requireAlive: Boolean = true): IBinder {
    ServiceManager.getService(name)?.let { binder ->
      if (!requireAlive || binder.pingBinder()) return binder
    }

    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
      Log.i(TAG, "Waiting for system service: $name (legacy fallback)")
      while (true) {
        ServiceManager.getService(name)?.let { binder ->
          if (!requireAlive || binder.pingBinder()) return binder
        }
        runCatching { Thread.sleep(1000) }
      }
    }

    val waiter = CompletableDeferred<IBinder>()
    if (!register(name, waiter)) {
      Log.w(TAG, "registerForNotifications($name) unavailable; using legacy wait")
      while (true) {
        ServiceManager.getService(name)?.let { binder ->
          if (!requireAlive || binder.pingBinder()) return binder
        }
        runCatching { Thread.sleep(1000) }
      }
    }
    // The registration can have landed between the first lookup and registerForNotifications.
    ServiceManager.getService(name)?.let { binder ->
      if (!requireAlive || binder.pingBinder()) waiter.complete(binder)
    }
    Log.i(TAG, "Waiting for system service: $name")
    return try {
      runBlocking { waiter.await() }
    } finally {
      registered[name]?.pending?.remove(waiter)
    }
  }

  private fun register(name: String, waiter: CompletableDeferred<IBinder>): Boolean {
    val entry = registered.computeIfAbsent(name) { Registrations() }
    synchronized(entry.lock) {
      entry.pending.add(waiter)
      if (entry.callback == null) {
        val callback =
            object : IServiceCallback.Stub() {
              override fun onRegistration(registeredName: String, binder: IBinder?) {
                if (registeredName != name) return
                val target = binder ?: ServiceManager.getService(name) ?: return
                dispatch(name, target)
              }

              override fun asBinder(): IBinder = this
            }
        val ok =
            runCatching { getSystemServiceManager().registerForNotifications(name, callback) }
                .onFailure { Log.w(TAG, "registerForNotifications($name) failed", it) }
                .isSuccess
        if (!ok) {
          entry.pending.remove(waiter)
          return false
        }
        entry.callback = callback
      }
      return true
    }
  }

  private fun dispatch(name: String, binder: IBinder) {
    val entry = registered[name] ?: return
    val waiters = entry.pending.toList()
    entry.pending.removeAll(waiters.toSet())
    waiters.forEach { it.complete(binder) }
  }
}
