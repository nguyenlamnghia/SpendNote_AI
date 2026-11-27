# Keep Sherpa-ONNX JNI classes, methods, and fields accessed from native code.
-keep class com.k2fsa.sherpa.onnx.** { *; }
-dontwarn com.k2fsa.sherpa.onnx.**

# Keep TensorFlow Lite JNI classes.
-keep class org.tensorflow.lite.** { *; }
-dontwarn org.tensorflow.lite.**

# Keep WorkManager CoroutineWorker and Room WorkDatabase_Impl instantiated via reflection under R8 full-mode.
-keep class vn.edu.hust.spendnote.EveningReminderWorker { *; }
-keep class * extends androidx.room.RoomDatabase { public <init>(); }
-keep class androidx.work.impl.WorkDatabase_Impl { *; }
