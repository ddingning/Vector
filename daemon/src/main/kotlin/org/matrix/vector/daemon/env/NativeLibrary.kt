package org.matrix.vector.daemon.env

import android.annotation.SuppressLint
import android.os.Build
import android.os.Process

/**
 * Explicitly loads the daemon's native JNI library.
 *
 * This used to happen as a side effect of initializing LogcatMonitor. That reader has been removed,
 * so Dex2OatServer.doMountNative and ObfuscationManager's JNI entry points now need this called
 * before they are touched. The path is the same one LogcatMonitor used: the module's daemon.apk
 * class path embedded zip library.
 */
object NativeLibrary {
  @Volatile private var loaded = false

  @Synchronized
  fun ensureLoaded() {
    if (loaded) return
    val classPath = System.getProperty("java.class.path", "")
    val abi =
        if (Process.is64Bit()) Build.SUPPORTED_64_BIT_ABIS[0] else Build.SUPPORTED_32_BIT_ABIS[0]
    load("$classPath!/lib/$abi/${System.mapLibraryName("daemon")}")
    loaded = true
  }

  @SuppressLint("UnsafeDynamicallyLoadedCode")
  private fun load(path: String) {
    System.load(path)
  }
}
