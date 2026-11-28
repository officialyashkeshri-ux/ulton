# Porcupine wake word uses JNI.
-keep class ai.picovoice.** { *; }
# kotlinx.serialization JSON tree API is used reflectively-free; keep metadata for safety.
-keepattributes *Annotation*, InnerClasses
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
# Accessibility and notification services are referenced from the manifest (kept by AAPT rules).
