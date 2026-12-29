package com.dalecorex.skydive

import android.content.Context
import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File

class PiperTts(context: Context) {
    data class AudioClip(val sampleRate: Int, val samples: FloatArray)

    private val context = context.applicationContext
    private var tts: OfflineTts? = null
    val isReady: Boolean get() = tts != null

    @Synchronized
    fun initialize() {
        if (tts != null) return
        val modelDir = File(context.filesDir, "piper")
        val modelFile = File(modelDir, "en_US-lessac-low.onnx")
        if (!modelFile.exists()) {
            copyAssetsRecursively(context.assets, "piper", modelDir)
        }
        require(modelFile.isFile) { "Piper model was not packaged." }
        val config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = modelFile.absolutePath,
                    lexicon = "",
                    tokens = File(modelDir, "tokens.txt").absolutePath,
                    dataDir = File(modelDir, "espeak-ng-data").absolutePath,
                    dictDir = "",
                    lengthScale = 1.0f,
                    noiseScale = 0.667f,
                    noiseScaleW = 0.8f
                ),
                numThreads = 2,
                debug = false,
                provider = "cpu"
            ),
            ruleFsts = "",
            maxNumSentences = 2
        )
        tts = OfflineTts(assetManager = null, config = config)
    }

    @Synchronized
    fun synthesize(text: String): AudioClip {
        val engine = tts ?: throw IllegalStateException("Piper TTS is not ready.")
        val audio = engine.generate(text = text, sid = 0, speed = 1.0f)
        return AudioClip(audio.sampleRate, audio.samples)
    }

    @Synchronized
    fun release() {
        tts?.release()
        tts = null
    }

    private fun copyAssetsRecursively(assetManager: AssetManager, assetPath: String, targetDir: File) {
        val children = assetManager.list(assetPath) ?: emptyArray()
        if (children.isEmpty()) {
            targetDir.parentFile?.mkdirs()
            assetManager.open(assetPath).use { input -> targetDir.outputStream().use { input.copyTo(it) } }
            return
        }
        targetDir.mkdirs()
        for (child in children) {
            copyAssetsRecursively(assetManager, "$assetPath/$child", File(targetDir, child))
        }
    }
}
