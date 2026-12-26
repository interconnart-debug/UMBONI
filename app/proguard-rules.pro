# Preserve line numbers for readable crash stack traces
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod

# Keep all @Keep annotated classes and members (Firestore models, etc.)
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# Keep Firestore data models for reflection-based toObject() / toObjects()
-keep class com.example.data.model.** { *; }
-keepclassmembers class com.example.data.model.** {
    public <init>(...);
    <fields>;
    public <methods>;
}

# Room database & generated implementations
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class com.example.data.local.** { *; }

# Jetpack Credential Manager & Google Identity (REQUIRED for Google Sign-In under R8)
-keep class androidx.credentials.** { *; }
-keep interface androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-keep class * implements androidx.credentials.CredentialProvider { *; }
-keep class androidx.credentials.playservices.** { *; }

# Firebase Auth & Firestore reflection/gRPC keep rules
-keep class com.google.firebase.auth.** { *; }
-keep class com.google.firebase.firestore.** { *; }
-keepattributes Exceptions
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn io.grpc.**
-dontwarn io.perfmark.**
-dontwarn java.lang.instrument.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn com.google.j2objc.annotations.**
-dontwarn org.checkerframework.**
-dontwarn sun.misc.Unsafe
-dontwarn kotlinx.coroutines.debug.**
