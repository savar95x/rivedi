# sherpa-onnx's native code reads and builds these classes by name.
-keep class com.k2fsa.sherpa.onnx.** { *; }
# Only commons-compress's bzip2 reader is used; the rest of it mentions libraries that aren't here.
-dontwarn org.apache.commons.**
-dontwarn org.tukaani.xz.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**
-dontwarn org.objectweb.asm.**
