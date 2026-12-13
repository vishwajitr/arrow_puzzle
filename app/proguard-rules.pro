# Keep line numbers in crash reports (Play Console de-obfuscates with the uploaded mapping file).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# WorkManager (pulled in by the Ads SDK) creates its Room database by reflection (WorkDatabase_Impl's
# no-arg constructor); R8 full mode strips it otherwise and the release build crashes at startup.
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# review-ktx references a compile-time-only annotation from play-services-basement
-dontwarn com.google.android.gms.common.annotation.NoNullnessRewrite

# OkHttp (pulled in by an ad network SDK) probes optional TLS providers the app does not ship
-dontwarn org.bouncycastle.jsse.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
