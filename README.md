# Skydive Mobile

Android v1 companion prototype for Skydive.

## v1 flow

- Speak a supported command with Android speech recognition.
- Start a MediaProjection screen preview.
- Review the parsed action and approve or deny it.
- Approved actions open settings or use accessibility for home, back, and notifications.

## Limits

This prototype controls the Android device. It does not include the desktop companion or AI command routing.

## Build

```sh
export ANDROID_HOME=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk-17
./gradlew --no-daemon assembleDebug
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`.
