# Offline audio

The Android app includes local text-to-speech and speech-to-text models. Audio does not require a network connection after the APK is installed.

## Text to speech

- Runtime: sherpa-onnx Android AAR, stored at `app/libs/sherpa-onnx-1.13.2.aar`.
- Voice: `vits-piper-en_US-lessac-low-int8`, an English US Piper VITS model.
- The Gradle `downloadAudioModels` task downloads the voice bundle and packages it under `piper/` in the APK assets. Only English eSpeak data is retained; unused language dictionaries are removed during the build.
- On first launch, `PiperTts` copies the model to private app storage and initializes the local engine. Generated audio is played with `AudioTrack`.

## Speech to text

- Runtime: `com.alphacephei:vosk-android:0.3.75` with JNA.
- Model: Vosk `model-en-us`, downloaded from the official Vosk Android demo repository by `downloadAudioModels` and packaged under `model-en-us/` in the APK assets.
- `OfflineSpeechRecognizer` unpacks the model with Vosk `StorageService` and uses `SpeechService` for microphone recognition.
- The app requests `RECORD_AUDIO` permission before listening. Tap **SPEAK** again or **CANCEL CURRENT TOOL REQUEST** to stop recognition.

## Build behavior

The first Gradle build needs network access to download the model bundles. Subsequent builds reuse `app/build/generated/audio`. The model files are embedded in the APK, so recognition and synthesis work offline at runtime.

Review the upstream model card, Vosk documentation, and sherpa-onnx license before redistributing the app or models.

## Limitations

- The APK currently packages ARM64 (`arm64-v8a`) native libraries for phones such as the Infinix.
- The bundled models are English US only.
- The Piper voice is a low-quality/int8 model to keep the APK smaller; synthesis may be slower than a cloud service on some devices.
- First-launch model unpacking can take time.
- The Kotlin Multiplatform web client does not bundle these native Android audio models.
- Physical-device testing is still required for microphone input, audio output, and model loading.
