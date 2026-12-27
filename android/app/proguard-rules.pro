# Rules are added with the code that needs them (DESIGN.md "Dependencies").

# firebase-components 16.1.0 (pulled in by play-services-code-scanner / ML Kit) keeps
# ComponentRegistrar classes without keeping their no-arg constructors. Under R8 full mode,
# <init>() is stripped, causing MlKitInitProvider to fail instantiating
# CommonComponentRegistrar and VisionCommonRegistrar (NoSuchMethodException) and breaking
# GmsBarcodeScanning in release builds.
-keep class * implements com.google.firebase.components.ComponentRegistrar {
    <init>();
}
-keep @androidx.annotation.Keep class com.google.mlkit.** {
    <init>();
}
