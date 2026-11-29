# Couchmate uses no reflection; the libraries (OkHttp, Coil, Media3, Compose) ship their own rules.
# Keep line numbers so crash reports stay readable.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Standalone mode: the small local server (NanoHTTPD).
-keep class fi.iki.elonen.** { *; }
