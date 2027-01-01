-dontnote android.net.http.*
-dontnote org.apache.http.**
-keep class org.fossify.** { *; }
-dontwarn org.fossify.**

# Removed from the SDK in API 37, but still used on older devices by the fingerprint library of Commons.
-dontwarn android.hardware.fingerprint.FingerprintManager
-dontwarn android.hardware.fingerprint.FingerprintManager$*
