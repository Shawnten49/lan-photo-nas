# LanPhotoNAS release rules.
#
# The application parses HTTP JSON manually with org.json and does not include
# Retrofit, Gson, Moshi or kotlinx-serialization. Keep the network DTOs because
# they also cross coroutine/WorkManager boundaries and preserve field names for
# present and future reflective serializers.

-keepattributes Signature
-keepattributes InnerClasses
-keepattributes EnclosingMethod
-keepattributes *Annotation*
-keepattributes RuntimeVisibleAnnotations
-keepattributes RuntimeInvisibleAnnotations
-keepattributes RuntimeVisibleParameterAnnotations
-keepattributes RuntimeInvisibleParameterAnnotations

# API DTOs and application data contracts.
-keep class com.lanphotonas.app.network.*Dto { *; }
-keep class com.lanphotonas.app.network.*Request { *; }
-keep class com.lanphotonas.app.network.*Response { *; }
-keep class com.lanphotonas.app.network.HashCheckResponse { *; }
-keep class com.lanphotonas.app.network.AuthUser { *; }
-keep class com.lanphotonas.app.network.AuthSession { *; }

# Room entities, DAOs and account-scoped backup records are reflected by Room.
-keep class com.lanphotonas.app.data.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class com.lanphotonas.app.data.LocalMediaDatabase_Impl { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep @androidx.room.Database class * { *; }
-keepclassmembers class * {
    @androidx.room.* <methods>;
}

# WorkManager reconstructs workers from their class name and constructor.
-keep class com.lanphotonas.app.upload.ChunkedUploadWorker { *; }

# ViewModelProvider creates these through reflection.
-keep class com.lanphotonas.app.**ViewModel { *; }

# Kotlin, coroutines and common JVM contracts.
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}

# OkHttp probes optional TLS providers that are not packaged.
-dontwarn okhttp3.internal.platform.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn org.slf4j.**
-dontwarn javax.annotation.**

# Coil supplies consumer rules; preserve names for diagnostics/component lookup.
-keepnames class coil.** { *; }
-keepnames class io.coil_kt.** { *; }

# CameraX selects its default Camera2 provider through a stable class name.
-keep class androidx.camera.camera2.Camera2Config$DefaultProvider { *; }
-dontwarn androidx.camera.**

# Barcode scanners and returned Barcode objects cross ML Kit Task listeners.
-keep class com.google.mlkit.vision.barcode.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_barcode.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**

# Retrofit is not currently used. These rules activate safely if it is added.
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keepclasseswithmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn retrofit2.**

