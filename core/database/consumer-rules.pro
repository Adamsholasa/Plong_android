# ProGuard rules for :core:database — preserve Room enum constant names stored as TEXT
-keep enum com.plong.core.database.model.** { *; }
-keepclassmembers class com.plong.core.database.model.** { *; }
