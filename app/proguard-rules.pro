# Convo Chat R8 rules (v6.3.0, first minified release).
#
# Audit summary (docs/RESEARCH-2026-12-15.md round 2): the dangerous surface is
# Firebase object mapping. Models are written/read by reflection with no
# @PropertyName/@Keep anywhere, so renaming a model field or getter silently
# changes the stored Firestore/RTDB field name and breaks cross-version data,
# security rules and the Cloudflare Workers. Everything else reflective
# (Gson, kotlinx-serialization, WebView JS bridges, Parcelable, dynamic class
# loading, resource-by-name) is absent from the codebase.

# Signature: Firestore/RTDB mapper needs generic types (List<MessageEditRecord>,
# Map<String,Map<String,Long>> Group.pollVotes, Post.mediaReactions). Without
# it nested models deserialize as HashMap.
-keepattributes Signature,InnerClasses,EnclosingMethod
-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations
# Readable crash traces; CI archives mapping.txt per release to deobfuscate.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Firebase-mapped models live in com.example.data (User, Message, Story, Post,
# Group, GroupMessage, FriendRequest, MessageRequest, ActivityNotification,
# FeatureRequest, PremiumRequest, StorageRoutingConfig, FlagshipConfig and
# nested edit/comment records). Keep the whole package verbatim: it is small,
# and it future-proofs any model added here. Room entities/AppDatabase and the
# generated *_Impl classes also live in this package, so Room's reflective
# AppDatabase_Impl lookup is covered too.
-keep class com.example.data.** { *; }

# WebRTC (io.github.webrtc-sdk:android): treat the AAR as shipping no consumer
# rules. Native code calls Java by name via JNI (@CalledByNative), and
# call/CameraEffects.kt CallTorch reflects into Camera2Session fields by name
# (currentSession, captureSession, cameraDevice, surface, cameraThreadHandler,
# captureFormat, fpsUnitFactor, framerate/min/max) and checks
# simpleName == "Camera2Session". The Java layer is small next to the .so.
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**
# Harmless if absent in this WebRTC build; needed by newer JNI glue.
-keep class org.jni_zero.** { *; }
-dontwarn org.jni_zero.**

# Enum persisted by name in SharedPreferences (ui/MapExtras.kt MapTileStyle).
-keepclassmembers enum com.example.ui.MapTileStyle {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Deliberately NOT kept: com.google.firebase.**, androidx.**, coil.**,
# okhttp3.**, retrofit2.**, moshi — those AARs ship their own consumer rules
# (verified against mapping/release/configuration.txt after the first build).
# Manifest components, the PlayerView layout class and ChatViewModel's
# (Application) constructor are covered by AAPT2/Lifecycle generated rules.
