
# Map (MapLibre): OkHttp is excluded on purpose (the app never connects; MapLibre's HTTP module is
# replaced by OfflineModuleProvider). MapLibre's own default HttpRequestImpl still references it.
-dontwarn okhttp3.**
-dontwarn okio.**

# ZIM libraries: zstd-jni is called from native code (JNI): keep its classes and members as they are.
-keep class com.github.luben.zstd.** { *; }
-dontwarn com.github.luben.zstd.**

# "Respuesta con IA" (F19, OffArk + IA build): liboffark_llm.so calls Sink.onPiece([B)Z by name.
-keep interface org.offark.app.llm.LlamaNative$Sink { *; }
-keepclassmembers class * implements org.offark.app.llm.LlamaNative$Sink { boolean onPiece(byte[]); }
