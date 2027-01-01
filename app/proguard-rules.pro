# EventBus
-keepattributes *Annotation*
-keepclassmembers class ** {
    @org.greenrobot.eventbus.Subscribe <methods>;
}
-keep enum org.greenrobot.eventbus.ThreadMode { *; }

-keep class androidx.compose.runtime.** { *; }

# accessed from JNI by name
-keep class com.k2fsa.sherpa.onnx.** { *; }
