# The release build leaves out library code the app never uses (most of it icons), which makes the
# app smaller, start faster and scroll smoother. Names stay readable, so error reports do too.
-dontobfuscate
-keepattributes *Annotation*,InnerClasses,EnclosingMethod,Signature,Exceptions,SourceFile,LineNumberTable

# Our own code stays whole: nothing in it is found by name at run time by accident.
-keep class com.keval.vids.** { *; }
-keep class com.keval.music.core.** { *; }

# The YouTube extractor, and the JavaScript engine it runs YouTube's player code with (found by name).
-keep class org.schabi.newpipe.extractor.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.** { *; }
-keep class com.grack.nanojson.** { *; }
-keep class org.jsoup.** { *; }
-keep class * extends com.google.protobuf.GeneratedMessageLite { *; }

# Android Auto, the notification and the media buttons talk to these from outside the app.
-keep class androidx.media3.session.** { *; }

# What the page behind sign-in calls by name.
-keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }

# Desktop Java parts of the libraries that Android doesn't have and the app never reaches.
-dontwarn java.beans.**
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**
-dontwarn org.jspecify.annotations.**
-dontwarn com.google.re2j.**
-dontwarn org.mozilla.javascript.tools.**
-dontwarn org.slf4j.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
