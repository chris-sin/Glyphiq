# R8 (AGP 9 `optimization`, packageScope androidx/kotlin) moved parts of Kotlin's multi-file facades
# (kotlin.collections.CollectionsKt__*Kt) out of their package while their package-private superclass stayed:
# the release build then crashed at startup with IllegalAccessError. Keep those classes in their packages.
-keeppackagenames kotlin.**,kotlinx.**,androidx.**
