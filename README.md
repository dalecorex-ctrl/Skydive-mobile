# SKYDALE

SKYDALE is an Android voice-first AI computer operator companion with screen preview, explicit approval before actions, and connected tool support.

## Android build

```sh
export ANDROID_HOME=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk-17
./gradlew --no-daemon assembleDebug
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`.

## Branding assets

- Editable master logo: `app/src/main/assets/skydale-logo.svg`
- Android launcher icon: adaptive icon resources in `app/src/main/res/mipmap-anydpi-v26`.
