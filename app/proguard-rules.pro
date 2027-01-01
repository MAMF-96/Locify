# geo_host.py reaches these by name
-keep class com.geosleuth.engine.NativeModels { *; }
-keep class com.geosleuth.engine.NativeModels$Output { *; }
# ONNX Runtime's native code creates and reads these by name
-keep class ai.onnxruntime.** { *; }
# ML Kit looks its parts up by class; shrinking them makes text recognition fail in release builds only
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }
-keep class com.google.firebase.components.** { *; }
