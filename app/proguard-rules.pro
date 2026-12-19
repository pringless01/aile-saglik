-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
-renamesourcefileattribute SourceFile

# secp256k1 JNI bindings (loaded natively by secp256k1-kmp-jni-android)
-keep class fr.acinq.secp256k1.** { *; }
