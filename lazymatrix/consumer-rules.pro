# Android does not execute JNA's desktop AWT integration.
-dontwarn java.awt.**

# JNA's native loader references its Java peers by name.
-keep class com.sun.jna.* { *; }

# Native.register resolves the generated methods by name and uses their JVM signatures.
-keepclasseswithmembers,includedescriptorclasses class uniffi.grid_engine.** { native <methods>; }

# JNA reads @Structure.FieldOrder and looks up matching fields and constructors.
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keep class uniffi.grid_engine.** extends com.sun.jna.Structure {
    <init>(...);
    <fields>;
}

# Retain the methods JNA discovers on any generated callback interface that is used.
-keepclassmembers interface uniffi.grid_engine.** extends com.sun.jna.Callback {
    public <methods>;
}
