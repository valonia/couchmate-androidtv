# Couchmate uses no reflection; the libraries (OkHttp, Coil, Media3, Compose) ship their own rules.
# Keep line numbers so crash reports stay readable.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Standalone mode: QuickJS calls the host object through reflection on its interface.
-keep interface app.couchmate.standalone.JsHost { *; }
-keep class app.cash.quickjs.** { *; }
-keep class fi.iki.elonen.** { *; }
