# ZXing 通过反射构造 reader，整体保留
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**

# 枚举通过 valueOf / values 使用，名字不能被裁剪
-keepclassmembers enum * { *; }
-keepnames enum com.totp.project.**

# Compose / Kotlin 元数据
-keepattributes *Annotation*, InnerClasses, Signature
-dontwarn androidx.compose.**
-dontwarn kotlinx.coroutines.**

# 设备信息页通过反射读取 android.os.Build 字段（框架类，不在本包里）
-dontwarn android.os.**

# bouncycastle 只用到 scrypt，其余裁剪掉
-dontwarn org.bouncycastle.**
