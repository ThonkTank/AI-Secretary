# Shrink and optimize the Compose product graph without making production diagnostics opaque.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# JNI looks up the exported inference function by its Java class and method names.
-keep class de.thonktank.autosecretary.agent.NativeInference { native <methods>; }
