# Xray core (gomobile) is called by reflection
-keep class go.** { *; }
-keep class libv2ray.** { *; }
-keepclassmembers class * { native <methods>; }
-dontwarn go.**
-dontwarn libv2ray.**
