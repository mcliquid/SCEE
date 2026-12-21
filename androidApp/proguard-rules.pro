# The simple names of these classes are used as stable identifiers: They are persisted in the
# database and in the preferences (quest types, overlays, messages) and exchanged between
# devices via QR code. So their class names must not be obfuscated.
# See ObjectTypeRegistry, EditType.name, Message.classFromSimpleName.
-keepnames class * implements de.westnordost.streetcomplete.data.osm.edits.EditType
-keepnames class * implements de.westnordost.streetcomplete.data.quest.QuestType
-keepnames class * implements de.westnordost.streetcomplete.data.overlays.Overlay
-keepnames class * implements de.westnordost.streetcomplete.data.messages.Message
# used in log messages. See ElementEditsUploader
-keepnames class * implements de.westnordost.streetcomplete.data.osm.edits.ElementEditAction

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
