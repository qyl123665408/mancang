# 漫藏 ProGuard 规则
# kotlinx.serialization 生成的序列化器
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.mancang.shelf.data.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.mancang.shelf.data.**$$serializer { *; }
-keep class com.mancang.shelf.data.Backup* { *; }