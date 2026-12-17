package org.matrix.vector.bootstrap

import android.os.IBinder
import android.os.IServiceCallback
import android.os.IServiceManager
import android.os.ServiceManager
import com.android.internal.os.BinderInternal
import hidden.HiddenApiBridge
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference

/**
 * Event-driven servicemanager wait used by the native system_server handshake before the
 * obfuscated framework DEX has been fetched. Kept by a fixed name in proguard-rules.pro and loaded
 * from the raw vector.dex by the native module when the daemon's rendezvous service is not
 * registered yet.
 */
object ServiceWaiter {
    @JvmStatic
    fun waitForService(name: String): IBinder? {
        ServiceManager.getService(name)?.let { return it }

        val latch = CountDownLatch(1)
        val result = AtomicReference<IBinder?>()
        val callback =
            object : IServiceCallback.Stub() {
                override fun onRegistration(serviceName: String, binder: IBinder?) {
                    if (serviceName == name && binder != null && result.compareAndSet(null, binder)) {
                        latch.countDown()
                    }
                }

                override fun asBinder(): IBinder = this
            }

        val registered =
            runCatching {
                    val sm =
                        IServiceManager.Stub.asInterface(
                            HiddenApiBridge.Binder_allowBlocking(BinderInternal.getContextObject()))
                    sm.registerForNotifications(name, callback)
                    true
                }
                .getOrDefault(false)
        if (!registered) return null

        // Close the race between the initial lookup and registerForNotifications.
        ServiceManager.getService(name)?.let {
            if (result.compareAndSet(null, it)) latch.countDown()
        }
        latch.await()
        return result.get()
    }
}
