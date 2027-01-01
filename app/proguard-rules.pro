-keep class org.mlm.adblock.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class com.subhadip.shieldlite.** { *; }
-keepclassmembers class com.subhadip.shieldlite.MainActivity$ShieldLiteBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations,AnnotationDefault
