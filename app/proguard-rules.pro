# org.tukaani.xz y okhttp traen sus propias reglas o no usan reflexión.
-dontwarn org.tukaani.xz.**
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
# Reflexión sobre el campo pid de java.lang.Process (clase del sistema, no se ofusca)
-keep class com.lalocf.cubehost.** { *; }
