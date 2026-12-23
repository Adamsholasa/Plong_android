# Plong R8 / ProGuard rules (Phase 3 release optimization)
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep Shizuku UserService and AIDL interfaces under R8 full mode
-keep class com.plong.engine.privilege.shizuku.PlongShizukuUserService { *; }
-keep class com.plong.engine.privilege.shizuku.IPlongShizukuService** { *; }
-keep class rikka.shizuku.ShizukuProvider { *; }

# Keep Room enum names used by PlongTypeConverters
-keepclassmembers enum com.plong.core.database.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
