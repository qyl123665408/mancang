package com.mancang.shelf.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector
import com.mancang.shelf.util.PersonBox
import java.io.File

/**
 * 3.4 离线人物检测（MediaPipe Tasks Vision Object Detector + EfficientDet-Lite0 int8，模型随 APK 打包在 assets/models）。
 *  - 纯本地 CPU 推理，不联网、不上传任何图片；不依赖 Google Play 服务；
 *  - 输入缩小到最长边约 640px 的小图，只为找「人物在哪里」，真正裁剪时再从原图按区域解码 480×640；
 *  - 任何模型加载 / 推理 / 坏图错误都不崩溃：返回 null 表示检测器不可用（调用方回退旧缩略图规则且不写失败缓存），
 *    返回空列表表示图能解码但没有可用人物。
 */
class PersonDetector(context: Context) {
    private val appContext = context.applicationContext
    private val lock = Any()
    private var detector: ObjectDetector? = null

    private fun getDetector(): ObjectDetector? = synchronized(lock) {
        detector?.let { return it }
        val created = runCatching {
            val base = BaseOptions.builder()
                .setModelAssetPath(MODEL_ASSET)
                .setDelegate(Delegate.CPU)
                .build()
            val options = ObjectDetector.ObjectDetectorOptions.builder()
                .setBaseOptions(base)
                .setRunningMode(RunningMode.IMAGE)
                .setMaxResults(8)
                .setScoreThreshold(0.25f)
                .build()
            ObjectDetector.createFromOptions(appContext, options)
        }.getOrNull()
        detector = created
        created
    }

    /** 检测一张已解码位图（MediaPipe 返回像素坐标，这里按位图宽高归一化到 0..1）；返回 null 表示检测器不可用 / 推理异常。 */
    fun detectBitmap(bitmap: Bitmap): List<PersonBox>? {
        val d = getDetector() ?: return null
        return runCatching {
            val image = BitmapImageBuilder(bitmap).build()
            val result = d.detect(image)
            val dets = result.detections()
            dets.mapNotNull { det ->
                val cat = det.categories().firstOrNull {
                    it.categoryName().equals("person", ignoreCase = true) || it.index() == 0
                } ?: return@mapNotNull null
                val r = det.boundingBox()
                // MediaPipe boundingBox 是位图像素坐标，PersonBox 约定为 0..1 归一化坐标
                com.mancang.shelf.util.PersonThumbRules.normalizeBox(
                    r.left, r.top, r.right, r.bottom, cat.score(), bitmap.width, bitmap.height,
                )
            }
        }.getOrNull()
    }

    /**
     * 读取图片文件并缩小后检测。返回 null=检测器不可用；空列表=不是有效图片或没有人物。
     * 不修改原图。
     */
    fun detectFile(file: File): List<PersonBox>? {
        if (!file.isFile || file.length() <= 0L) return emptyList()
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(file.absolutePath, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return emptyList()
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxSide / sample > DETECT_MAX_SIDE) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }.getOrNull() ?: return emptyList()
        return try {
            detectBitmap(bmp)
        } finally {
            runCatching { bmp.recycle() }
        }
    }

    fun close() {
        synchronized(lock) {
            runCatching { detector?.close() }
            detector = null
        }
    }

    companion object {
        const val MODEL_ASSET = "models/efficientdet_lite0_int8.tflite"
        const val MODEL_NAME = "EfficientDet-Lite0 (int8, COCO person)"
        const val DETECT_MAX_SIDE = 640
    }
}