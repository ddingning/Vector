-keepclasseswithmembers class org.matrix.vector.core.Main {
    public static void forkCommon(boolean, boolean, java.lang.String, java.lang.String, android.os.IBinder);
}
-keepclasseswithmembers,includedescriptorclasses class * {
    native <methods>;
}
-keepclasseswithmembers class org.matrix.vector.service.BridgeService {
    public static boolean *(android.os.IBinder, int, long, long, int);
}
-repackageclasses
-allowaccessmodification


# Loaded from the raw vector.dex by the native handshake before the obfuscated framework loads.
-keep class org.matrix.vector.bootstrap.ServiceWaiter {
    public static android.os.IBinder waitForService(java.lang.String);
}
