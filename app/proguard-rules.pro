# ============================================================================
# AGGRESSIVE OBFUSCATION & REPACKAGING FOR REVERSE ENGINEERING HARDENING
# ============================================================================

# Multiple optimization passes for max dead code elimination and inlining
-optimizationpasses 5

# Repackage all obfuscated classes into flat root package to hide module structure
-repackageclasses ''

# Broaden access modifiers to maximize R8 class merging and method inlining
-allowaccessmodification

# Overload method signatures aggressively to confuse bytecode decompilers
-overloadaggressively

# Use unique class member names to hinder automated de-obfuscation mapping
-useuniqueclassmembernames

# ============================================================================
# STRIP SENSITIVE METADATA & DEBUG INFORMATION
# ============================================================================

# Rename SourceFile attribute to obscure real Kotlin/Java source filenames
-renamesourcefileattribute SourceFile

# Strip local variable names, line tables, and source files while keeping essential annotations
-keepattributes Exceptions, InnerClasses, EnclosingMethod, Signature, Filter, *Annotation*
-keepattributes !LocalVariableTable, !LocalVariableTypeTable

# ============================================================================
# STRIP LOGGING IN RELEASE BUILDS
# ============================================================================
-assumenosideeffects class android.util.Log {
    public static *** v(...);
    public static *** d(...);
    public static *** i(...);
    public static *** w(...);
    public static *** e(...);
    public static *** wtf(...);
}

# ============================================================================
# ANDROID COMPONENTS (Keep manifest entry points, obfuscate internal members)
# ============================================================================
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Application
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.content.ContentProvider
-keep public class * extends android.app.backup.BackupAgent
-keep public class * extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# ============================================================================
# KOTLIN & COROUTINES
# ============================================================================
-dontwarn kotlin.**
-dontwarn kotlinx.coroutines.**
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}

# ============================================================================
# KOTLIN SERIALIZATION
# ============================================================================
-dontwarn kotlinx.serialization.**
-keepclassmembers class * {
    *** Companion;
    *** $serializer;
}
-keepclassmembers class * implements kotlinx.serialization.KSerializer {
    public static *** INSTANCE;
}
-keep @kotlinx.serialization.Serializable class * { *; }

# ============================================================================
# DAGGER / HILT
# ============================================================================
-keepclassmembers class * {
    @javax.inject.Inject <init>(...);
    @jakarta.inject.Inject <init>(...);
}
-keep,allowobfuscation,allowshrinking class * implements dagger.hilt.internal.GeneratedComponent
-keep,allowobfuscation,allowshrinking class * implements dagger.hilt.internal.ComponentEntryPoint

# ============================================================================
# RETROFIT / OKHTTP / GSON
# ============================================================================
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn retrofit2.**
-keepclassmembers class * {
    @retrofit2.http.* <methods>;
}
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# ============================================================================
# SQLCIPHER & SQLITE
# ============================================================================
-keep class net.zetetic.database.** { *; }
-keepclasseswithmembernames class net.zetetic.database.** {
    native <methods>;
}
-dontwarn net.zetetic.database.**

# ============================================================================
# WORKMANAGER
# ============================================================================
-keep class * extends androidx.work.Worker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# ============================================================================
# AGORA SDK & NATIVE JNI
# ============================================================================
-keep class io.agora.** { *; }
-keepclasseswithmembernames class io.agora.** {
    native <methods>;
}
-dontwarn io.agora.**

# ============================================================================
# CLOUDINARY
# ============================================================================
-keep class com.cloudinary.** { *; }
-dontwarn com.cloudinary.**

# ============================================================================
# FIREBASE & GOOGLE SERVICES
# ============================================================================
-dontwarn com.google.firebase.**
-keep class com.google.firebase.provider.FirebaseInitProvider
