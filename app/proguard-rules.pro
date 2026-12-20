-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
-renamesourcefileattribute SourceFile

# secp256k1 JNI bindings (loaded natively by secp256k1-kmp-jni-android)
-keep class fr.acinq.secp256k1.** { *; }

# ML Kit uses firebase-components:16.1.0 whose consumer rule omits <init>() in R8 full mode,
# preventing MlKitInitProvider from instantiating TextRegistrar / BarcodeRegistrar at startup.
-keep class * implements com.google.firebase.components.ComponentRegistrar {
    <init>();
    public java.util.List getComponents();
}

# Play Services / ML Kit @KeepName entry points under R8 full mode
-keep @com.google.android.gms.common.annotation.KeepName class * {
    <init>(...);
    *;
}
