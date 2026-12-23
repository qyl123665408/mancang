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
# MediaPipe tasks-vision（人物检测模型）内部打包了 AutoValue 注解处理器，
# 其引用的 javax.lang.model 只在编译期存在，打包时忽略即可。
-dontwarn javax.lang.model.**
-dontwarn autovalue.**
-dontwarn com.google.auto.value.**
-keep class com.google.mediapipe.** { *; }
# MediaPipe 的 Graph 静态初始化通过 Flogger 的 FluentLogger.forEnclosingClass() 反查调用方类名；
# 必须保留 Flogger 的原始类名，并禁止 R8 优化/内联该调用链，否则真机抛
# IllegalStateException: no caller found on the stack，导致人物检测器初始化失败。
-keep class com.google.common.flogger.** { *; }
-keepattributes SourceFile,LineNumberTable
-dontwarn com.google.common.flogger.**
# protobuf-javalite 通过反射读写生成类字段（如 google.protobuf.Any.typeUrl_），字段被裁掉会导致
# MediaPipe 加载图配置时报 Field typeUrl_ not found；保留所有 GeneratedMessageLite 子类的字段与名称。
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite {
    <fields>;
}
-dontwarn com.google.mediapipe.proto.CalculatorProfileProto$CalculatorProfile
-dontwarn com.google.mediapipe.proto.GraphTemplateProto$CalculatorGraphTemplate
