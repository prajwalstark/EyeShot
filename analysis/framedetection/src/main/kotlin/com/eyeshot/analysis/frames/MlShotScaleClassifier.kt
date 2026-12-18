package com.eyeshot.analysis.frames

import android.content.Context
import android.graphics.Bitmap
import com.eyeshot.domain.model.Framing
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * Optional on-device shot-scale model (LiteRT / TensorFlow Lite).
 *
 * EyeShot does not ship a trained model. If `assets/models/shot_scale.tflite` is present
 * (input: 1×224×224×3 float32 RGB in 0..1; output: 1×7 scores in the order of [LABELS]) it is used;
 * otherwise [create] returns null and the heuristic classifiers are used instead. Results always
 * record which path produced them.
 */
class MlShotScaleClassifier private constructor(private val interpreter: Interpreter) : AutoCloseable {

    data class Prediction(val framing: Framing, val confidence: Float)

    fun classify(bitmap: Bitmap): Prediction {
        val scaled = Bitmap.createScaledBitmap(bitmap, INPUT, INPUT, true)
        val input = ByteBuffer.allocateDirect(4 * INPUT * INPUT * 3).order(ByteOrder.nativeOrder())
        val px = IntArray(INPUT * INPUT)
        scaled.getPixels(px, 0, INPUT, 0, 0, INPUT, INPUT)
        if (scaled !== bitmap) scaled.recycle()
        for (p in px) {
            input.putFloat(((p shr 16) and 0xFF) / 255f)
            input.putFloat(((p shr 8) and 0xFF) / 255f)
            input.putFloat((p and 0xFF) / 255f)
        }
        val out = Array(1) { FloatArray(LABELS.size) }
        interpreter.run(input, out)
        val scores = out[0]
        val best = scores.indices.maxBy { scores[it] }
        return Prediction(LABELS[best], scores[best].coerceIn(0f, 1f))
    }

    override fun close() = interpreter.close()

    companion object {
        const val ASSET = "models/shot_scale.tflite"
        private const val INPUT = 224
        val LABELS = listOf(
            Framing.EXTREME_WIDE, Framing.WIDE, Framing.MEDIUM, Framing.MEDIUM_CLOSE_UP,
            Framing.CLOSE_UP, Framing.EXTREME_CLOSE_UP, Framing.TOP_DOWN,
        )

        fun create(context: Context): MlShotScaleClassifier? = runCatching {
            val fd = context.assets.openFd(ASSET)
            val buffer = FileInputStream(fd.fileDescriptor).channel.use {
                it.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
            }
            MlShotScaleClassifier(Interpreter(buffer, Interpreter.Options().setNumThreads(2)))
        }.getOrNull()
    }
}
