# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.jaso1000.walkerlab.**$$serializer { *; }
-keepclassmembers class com.jaso1000.walkerlab.** { *** Companion; }
-keepclasseswithmembers class com.jaso1000.walkerlab.** { kotlinx.serialization.KSerializer serializer(...); }
-dontwarn org.slf4j.**
