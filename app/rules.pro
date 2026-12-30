# The core is called by name: JNA finds fields and methods by reflection.
-keep class com.sun.jna.** { *; }
-keep class uniffi.msgr.** { *; }
-dontwarn java.awt.**
