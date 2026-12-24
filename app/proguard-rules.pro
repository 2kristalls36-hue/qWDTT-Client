# Google Play Services & ML Kit Code Scanner (GmsBarcodeScanning)
-keep class com.google.android.gms.common.api.internal.** { *; }
-keep class com.google.android.gms.internal.** { *; }
-keep class com.google.android.gms.dynamite.** { *; }
-keep class com.google.android.gms.tasks.** { *; }
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.vision.barcode.** { *; }
-keep class com.google.android.gms.vision.** { *; }
-keep class com.google.android.gms.common.** { *; }

-dontwarn com.google.android.gms.**
-dontwarn com.google.mlkit.**

# WorkManager keeps its jobs in a Room database and creates it by class name at
# startup (androidx.startup). R8 broke that lookup and the app crashed on launch.
-keep class androidx.work.impl.WorkDatabase { *; }
-keep class androidx.work.impl.WorkDatabase_Impl { *; }
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# Reports of crashes: the lines of the code stay in the trace, its names are read with
# mapping.txt, which the release workflow puts next to the APK.
-keepattributes SourceFile,LineNumberTable
