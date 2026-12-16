# Protect Chaquopy JNI bridge and runtime classes
-keep class com.chaquo.python.** { *; }
-dontwarn com.chaquo.python.**
