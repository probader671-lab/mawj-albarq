# Keep file/line info so crash stack traces stay readable on user devices.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# org.json is part of the Android framework; nothing needed.
# OkHttp, Media3, ML Kit and TFLite ship their own consumer keep rules.

# Supabase REST responses are parsed with org.json manually (no reflection), so no model keeps are needed.
