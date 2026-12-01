# Preserve generic type signatures for Gson serialization/deserialization
-keepattributes Signature
-keepattributes *Annotation*

# Keep domain and data models serialized by Gson
-keep class com.luthfikarim.bagiwaris.domain.** { *; }
-keep class com.luthfikarim.bagiwaris.data.** { *; }

# Keep Gson TypeToken subclasses
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
