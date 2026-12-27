# Keep Shizuku UserService entry point, AIDL binder stub, and safety validator under R8 full mode
-keep class com.plong.engine.privilege.shizuku.PlongShizukuUserService { *; }
-keep class com.plong.engine.privilege.shizuku.IPlongShizukuService** { *; }
-keep class com.plong.engine.privilege.shizuku.ShizukuCommandValidator { *; }
-keep class com.plong.engine.privilege.shizuku.ShizukuShellCommandExecutor { *; }
-keep class com.plong.core.common.safety.ProtectedPackagePolicy { *; }
