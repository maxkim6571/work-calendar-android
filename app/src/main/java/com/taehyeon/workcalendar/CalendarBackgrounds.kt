package com.taehyeon.workcalendar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import java.io.File

/**
 * v1.2.7 달력 배경(달력 워터마크 · 순백 · 내 사진)을 Canvas에 그리는 Android 도우미.
 * 앱 달력(CalendarGridView)과 홈 화면 위젯(월간 · 오늘 태스크 · 연차·병가)이 함께 사용합니다.
 *
 * - 내 사진은 갤러리(OpenDocument 이미지 MIME)에서 골라 최대 1280px로 축소·EXIF 회전 보정 후
 *   filesDir/calendar_bg.jpg 로 저장합니다. (저장소 권한 추가 없음)
 */
object CalendarBackgrounds {
    private const val TAG = "CalendarBackgrounds"
    private const val JPEG_QUALITY = 88

    fun photoFile(context: Context): File =
        File(context.applicationContext.filesDir, BackgroundSettings.PHOTO_FILE_NAME)

    fun hasPhoto(context: Context): Boolean {
        val f = photoFile(context)
        return f.exists() && f.length() > 0L
    }

    fun loadPhoto(context: Context): Bitmap? {
        val f = photoFile(context)
        if (!f.exists() || f.length() <= 0L) return null
        return try {
            BitmapFactory.decodeFile(f.absolutePath)
        } catch (e: Exception) {
            Log.e(TAG, "배경 사진 읽기 실패", e)
            null
        }
    }

    fun deletePhoto(context: Context) {
        try {
            photoFile(context).delete()
        } catch (e: Exception) {
            Log.e(TAG, "배경 사진 삭제 실패", e)
        }
    }

    /** 갤러리에서 고른 사진을 축소·회전 보정해 filesDir/calendar_bg.jpg 로 저장합니다. */
    fun savePhotoFromUri(context: Context, uri: Uri): Boolean {
        return try {
            val resolver = context.contentResolver
            val orientation = try {
                resolver.openInputStream(uri)?.use {
                    ExifInterface(it).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            } catch (e: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false

            val opts = BitmapFactory.Options().apply {
                inSampleSize = BackgroundSettings.sampleSizeFor(bounds.outWidth, bounds.outHeight)
            }
            val decoded = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return false

            val rotated = applyExifRotation(decoded, orientation)
            val scale = BackgroundSettings.photoScale(rotated.width, rotated.height)
            val outBmp = if (scale < 0.999f) {
                Bitmap.createScaledBitmap(
                    rotated,
                    maxOf(1, (rotated.width * scale).toInt()),
                    maxOf(1, (rotated.height * scale).toInt()),
                    true
                )
            } else rotated

            val out = photoFile(context)
            out.parentFile?.mkdirs()
            val tmp = File(out.parentFile, out.name + ".tmp")
            val ok = tmp.outputStream().use { outBmp.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
            if (!ok || !tmp.exists() || tmp.length() <= 0L) {
                tmp.delete()
                return false
            }
            if (!tmp.renameTo(out)) {
                tmp.copyTo(out, overwrite = true)
                tmp.delete()
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "배경 사진 저장 실패", e)
            false
        }
    }

    private fun applyExifRotation(src: Bitmap, orientation: Int): Bitmap {
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
            else -> return src
        }
        return try {
            Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        } catch (e: Exception) {
            src
        }
    }

    /**
     * [area] 영역에 배경을 그립니다. 호출하는 쪽에서 미리 영역을 카드 모양으로 클립해 두면
     * 모서리가 둥글게 잘립니다.
     */
    fun drawBackdrop(
        canvas: Canvas,
        area: RectF,
        mode: String,
        opacity: Int,
        photo: Bitmap?,
        paint: Paint,
        markMaxWidth: Float? = null
    ) {
        when (BackgroundSettings.normalizeMode(mode)) {
            BackgroundSettings.MODE_NONE -> return
            BackgroundSettings.MODE_PHOTO -> {
                if (photo != null && !photo.isRecycled && photo.width > 0 && photo.height > 0) {
                    val crop = BackgroundSettings.centerCrop(
                        photo.width, photo.height,
                        area.width().toInt(), area.height().toInt()
                    )
                    val src = Rect(crop.left, crop.top, crop.right, crop.bottom)
                    val savedAlpha = paint.alpha
                    paint.style = Paint.Style.FILL
                    paint.alpha = BackgroundSettings.photoAlpha(opacity)
                    canvas.drawBitmap(photo, src, area, paint)
                    paint.alpha = savedAlpha
                } else {
                    drawCalendarWatermark(canvas, area, opacity, paint, markMaxWidth)
                }
            }
            else -> drawCalendarWatermark(canvas, area, opacity, paint, markMaxWidth)
        }
    }

    /**
     * v1.3.6 달력 모양 워터마크 (투명도 10% = 기준, 브랜드 표시 없는 범용 그림).
     * 100x100 좌표계에 달력 테두리(파랑) · 상단 머리띠(노랑) · 고리 2개 · 체크(파랑)를 그립니다.
     */
    fun drawCalendarWatermark(
        canvas: Canvas,
        area: RectF,
        opacity: Int,
        paint: Paint,
        markMaxWidth: Float? = null
    ) {
        var markW = area.width() * 0.46f
        if (markMaxWidth != null && markMaxWidth > 0f) markW = minOf(markW, markMaxWidth)
        if (markW <= 0f || area.height() <= 0f) return
        var scale = markW / 100f
        val maxH = area.height() * 0.82f
        if (100f * scale > maxH) scale = maxH / 100f
        if (scale <= 0f) return
        val size = 100f * scale
        val left = area.centerX() - size / 2f
        val top = area.centerY() - size / 2f

        val savedAlpha = paint.alpha
        val savedStyle = paint.style
        val savedStrokeWidth = paint.strokeWidth
        canvas.save()
        canvas.translate(left, top)
        canvas.scale(scale, scale)
        paint.style = Paint.Style.FILL
        paint.alpha = 255

        // 달력 카드 테두리 (둥근 사각 링 — 바깥 사각에서 안쪽 사각을 even-odd로 뺍니다)
        val ring = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            addRoundRect(RectF(10f, 16f, 90f, 90f), 12f, 12f, Path.Direction.CW)
            addRoundRect(RectF(15f, 21f, 85f, 85f), 8f, 8f, Path.Direction.CW)
        }
        paint.color = Color.argb(
            BackgroundSettings.watermarkAlpha(BackgroundSettings.BASE_ALPHA_OVAL, opacity),
            0x00, 0x58, 0xAB
        )
        canvas.drawPath(ring, paint)

        // 상단 머리띠 (노랑)
        val band = Path().apply {
            addRoundRect(
                RectF(10f, 16f, 90f, 44f),
                floatArrayOf(12f, 12f, 12f, 12f, 0f, 0f, 0f, 0f),
                Path.Direction.CW
            )
        }
        paint.color = Color.argb(
            BackgroundSettings.watermarkAlpha(BackgroundSettings.BASE_ALPHA_OVAL, opacity),
            0xFB, 0xD9, 0x14
        )
        canvas.drawPath(band, paint)

        // 달력 고리 2개
        paint.color = Color.argb(
            BackgroundSettings.watermarkAlpha(BackgroundSettings.BASE_ALPHA_OVAL, opacity),
            0x00, 0x58, 0xAB
        )
        canvas.drawRoundRect(RectF(30f, 8f, 37f, 28f), 3.5f, 3.5f, paint)
        canvas.drawRoundRect(RectF(63f, 8f, 70f, 28f), 3.5f, 3.5f, paint)

        // 체크 표시 (파랑)
        val check = Path().apply {
            moveTo(36f, 60f)
            lineTo(45f, 69f)
            lineTo(65f, 49f)
            lineTo(69f, 53f)
            lineTo(45f, 77f)
            lineTo(32f, 64f)
            close()
        }
        paint.color = Color.argb(
            BackgroundSettings.watermarkAlpha(BackgroundSettings.BASE_ALPHA_TEXT, opacity),
            0x00, 0x58, 0xA3
        )
        canvas.drawPath(check, paint)

        canvas.restore()
        paint.alpha = savedAlpha
        paint.style = savedStyle
        paint.strokeWidth = savedStrokeWidth
    }
}
