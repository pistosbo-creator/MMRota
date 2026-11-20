# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# Keep Room entities
-keep class com.gigucclone.data.model.** { *; }

# Keep Hilt generated classes
-keep class dagger.hilt.** { *; }
-keep class * extends dagger.hilt.android.HiltAndroidApp { *; }

# Keep Compose related
-keep class androidx.compose.** { *; }

# Keep Kotlin serialization
-keep class kotlinx.serialization.** { *; }

# Keep OkHttp
-keep class okhttp3.** { *; }

# Keep Retrofit
-keep class retrofit2.** { *; }

# Keep Google Play Services
-keep class com.google.android.gms.** { *; }

# Keep WorkManager
-keep class androidx.work.** { *; }

# Keep Coroutines
-keep class kotlinx.coroutines.** { *; }

# Keep Flow
-keep class kotlinx.coroutines.flow.** { *; }