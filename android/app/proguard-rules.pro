# Sherpa-ONNX JNI classes & native bridges
-keep class com.k2fsa.sherpa.onnx.** { *; }

# Google libphonenumber metadata & classes
-keep class com.google.i18n.phonenumbers.** { *; }

# Room entities, DAOs, and database
-keep class androidx.room.** { *; }
-keep class com.callannouncer.call_announcer.data.** { *; }

# Pigeon generated platform channel models & APIs
-keep class com.callannouncer.call_announcer.pigeons.** { *; }
