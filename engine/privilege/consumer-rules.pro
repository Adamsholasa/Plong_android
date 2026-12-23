# Keep Shizuku UserService entry point and AIDL binder stub under R8
-keep class com.plong.engine.privilege.shizuku.PlongShizukuUserService { *; }
-keep class com.plong.engine.privilege.shizuku.IPlongShizukuService** { *; }
