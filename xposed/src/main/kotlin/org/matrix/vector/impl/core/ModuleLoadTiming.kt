package org.matrix.vector.impl.core

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Process-local module load and hook-registration timing. Reported to the daemon on load completion
 * and after package lifecycle callbacks; the daemon stores raw aggregates and the manager only
 * formats them when a module page is opened.
 */
object ModuleLoadTiming {
    private class Record {
        @Volatile var loadNanos: Long = 0L
        val hookNanos = AtomicLong(0L)
        val hookCount = AtomicInteger(0)
    }

    private val records = ConcurrentHashMap<String, Record>()

    private fun record(packageName: String): Record =
        records.computeIfAbsent(packageName) { Record() }

    @JvmStatic
    fun begin(packageName: String): Long {
        record(packageName)
        return System.nanoTime()
    }

    @JvmStatic
    fun end(packageName: String, startNanos: Long, success: Boolean) {
        if (!success) return
        val elapsed = (System.nanoTime() - startNanos).coerceAtLeast(0L)
        record(packageName).loadNanos = elapsed
        report(packageName)
    }

    @JvmStatic
    fun measureLoad(packageName: String, block: () -> Boolean): Boolean {
        val started = begin(packageName)
        var success = false
        return try {
            block().also { success = it }
        } finally {
            end(packageName, started, success)
        }
    }

    fun recordHook(moduleId: String?, nanos: Long) {
        if (moduleId == null) return
        val r = record(moduleId)
        r.hookNanos.addAndGet(nanos.coerceAtLeast(0L))
        r.hookCount.incrementAndGet()
    }

    fun report(packageName: String) {
        val r = records[packageName] ?: return
        val load = r.loadNanos
        val hook = r.hookNanos.get()
        val count = r.hookCount.get()
        if (load <= 0L && hook <= 0L) return
        runCatching {
            VectorServiceClient.reportModuleTiming(packageName, load, hook, count)
        }
    }
}
