# The simple names of these classes are used as stable identifiers: They are persisted in the
# database and in the preferences (quest types, overlays, messages) and exchanged between
# devices via QR code. So they must not be obfuscated.
# See ObjectTypeRegistry, EditType.name, Message.classFromSimpleName.
-keep class de.westnordost.streetcomplete.quests.**
-keep class de.westnordost.streetcomplete.overlays.**
-keep class de.westnordost.streetcomplete.data.messages.**

# kotlinx-serialization (consumer rules; see also default R8 rules)
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-dontwarn org.slf4j.impl.StaticLoggerBinder

-keep,includedescriptorclasses class de.westnordost.streetcomplete.**$$serializer { *; }
-keepclassmembers class de.westnordost.streetcomplete.** {
    *** Companion;
}
-keepclasseswithmembers class de.westnordost.streetcomplete.** {
    kotlinx.serialization.KSerializer serializer(...);
}
