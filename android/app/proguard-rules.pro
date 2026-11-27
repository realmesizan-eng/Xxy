# Keep Gson, Retrofit, OkHttp, and Security-Crypto classes intact in R8 Release builds
-keep class com.zentrix.security.data.model.** { *; }
-keep class com.zentrix.security.data.network.** { *; }
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-dontwarn okhttp3.**
-dontwarn retrofit2.**
-dontwarn com.google.crypto.tink.**
