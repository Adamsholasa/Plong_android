# Plong R8 / ProGuard rules (Phase 3 & Security Hardening Phase 5)
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep Shizuku UserService, AIDL binder interfaces, and safety validator under R8 full mode
-keep class com.plong.engine.privilege.shizuku.PlongShizukuUserService { *; }
-keep class com.plong.engine.privilege.shizuku.IPlongShizukuService** { *; }
-keep class com.plong.engine.privilege.shizuku.ShizukuCommandValidator { *; }
-keep class com.plong.core.common.safety.ProtectedPackagePolicy { *; }
-keep class rikka.shizuku.ShizukuProvider { *; }

# Keep Room enum classes & exact constant names used by PlongTypeConverters (TEXT storage)
-keep enum com.plong.core.database.model.** { *; }
