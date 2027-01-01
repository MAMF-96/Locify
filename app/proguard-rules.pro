# geo_host.py reaches these by name
-keep class com.geosleuth.engine.NativeModels { *; }
-keep class com.geosleuth.engine.NativeModels$Output { *; }
# ONNX Runtime's native code creates and reads these by name
-keep class ai.onnxruntime.** { *; }
