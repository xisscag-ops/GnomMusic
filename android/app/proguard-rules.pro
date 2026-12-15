# Preserve Rust JNI entry points
-keep class com.musicgnom.app.Engine { *; }

# Keep ExoPlayer custom AudioProcessor & Android components safe from aggressive stripping
-keep class com.musicgnom.app.SpectrumAudioProcessor { *; }
-keep class com.musicgnom.app.PlaybackEvents$Listener { *; }

# Preserve readable stack traces if an issue ever occurs
-keepattributes SourceFile,LineNumberTable

# Suppress harmless optional annotations warnings from OkHttp / Media3
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
