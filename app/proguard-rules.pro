# JNI bindings: native code looks these classes up by name.
-keep class libclash.** { *; }
-keep class go.** { *; }
-keep interface libclash.** { *; }

# Provider is referenced from AndroidManifest.
-keep class dev.aster.app.core.ImportFileProvider { *; }

# SnakeYAML constructs mappings through its own resolver.
-keep class org.yaml.snakeyaml.** { *; }
-dontwarn org.yaml.snakeyaml.**

# Keep annotations used by Compose/reflection.
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod