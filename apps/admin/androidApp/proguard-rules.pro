# kotlinx.serialization：保留序列化器（Supabase 数据模型依赖它）
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.transitpulse.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.transitpulse.**$$serializer { *; }

# Ktor / OkHttp
-dontwarn org.slf4j.**
-dontwarn okhttp3.internal.platform.**

# 腾讯云 TRTC（官方要求保留，SDK 内部用 JNI 反射）
-keep class com.tencent.** { *; }
-dontwarn com.tencent.**
