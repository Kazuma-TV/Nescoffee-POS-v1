# ProGuard / R8 rules for Nescaffee POS
# Prepared for release minifyEnabled/shrinkResources rollout after release-signing verification.

# Preserve stack-trace line numbers for local crash logging & diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Room Database & Entities (generated *_Impl classes are referenced reflectively)
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep class com.example.data.local.entity.** { *; }
-keep class com.example.data.local.dao.** { *; }
-dontwarn androidx.room.paging.**

# Moshi JSON serialization & Kotlin codegen adapters
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault,Signature
-keep class kotlin.Metadata { *; }
-keep @com.squareup.moshi.JsonClass class * { *; }
-keep class **JsonAdapter { *; }
-keepclassmembers class * {
    @com.squareup.moshi.FromJson <methods>;
    @com.squareup.moshi.ToJson <methods>;
}
-keep class com.example.data.backup.** { *; }
-keep class com.example.data.snapshot.** { *; }
-dontwarn com.squareup.moshi.**

# Kotlinx Coroutines
-dontwarn kotlinx.coroutines.**
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}

# Firebase Firestore, Auth & Credential Manager (Google Sign-In)
-keepattributes *Annotation*
-keep class com.google.firebase.** { *; }
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-dontwarn com.google.firebase.**

# ZXing QR generation & decoding
-keep class com.google.zxing.** { *; }

# AndroidManifest components: Services, Workers & BroadcastReceiver
-keep class com.example.data.qris.QrisNotificationListenerService { *; }
-keep class com.example.data.qris.QrisKeepAliveService { *; }
-keep class com.example.data.reminder.ReminderWorker { *; }
-keep class com.example.data.reminder.BootReceiver { *; }
-keep class com.example.data.backup.BackupWorker { *; }

# Compose Navigation & DataStore Preferences
-dontwarn androidx.datastore.**
-keep class androidx.work.** { *; }
