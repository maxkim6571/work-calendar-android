package com.taehyeon.workcalendar

/**
 * v1.2.7 달력 배경 설정 (순수 Kotlin — JVM 단위 테스트로 검증).
 *
 * - bgMode: "pattern"(기본 달력 워터마크) / "none"(순백) / "photo"(내 사진)
 * - bgOpacity: 5 ~ 40 (정수 %, 기본 10 / 내 사진 선택 시 기본 15)
 * - 내 사진: filesDir/calendar_bg.jpg (최대 1280px 로 축소·EXIF 회전 보정 후 저장)
 */
object BackgroundSettings {
    const val MODE_PATTERN = "pattern"
    const val MODE_NONE = "none"
    const val MODE_PHOTO = "photo"

    const val DEFAULT_OPACITY = 10
    const val PHOTO_DEFAULT_OPACITY = 15
    const val MIN_OPACITY = 5
    const val MAX_OPACITY = 40

    const val MAX_PHOTO_PX = 1280
    const val PHOTO_FILE_NAME = "calendar_bg.jpg"

    // 기준 투명도 10%에서의 달력 워터마크 알파 (v1.2.2 값과 동일)
    const val BASE_ALPHA_PLATE = 15   // 0x0F ≈ 6%
    const val BASE_ALPHA_OVAL = 30    // 0x1E ≈ 12%
    const val BASE_ALPHA_TEXT = 22    // 0x16 ≈ 9%

    /** 알 수 없는 값(예전 저장값 포함)이면 기본 "pattern" 으로 보정합니다. */
    fun normalizeMode(mode: String?): String =
        when (mode?.trim()?.lowercase()) {
            MODE_NONE -> MODE_NONE
            MODE_PHOTO -> MODE_PHOTO
            MODE_PATTERN -> MODE_PATTERN
            else -> MODE_PATTERN
        }

    /** 투명도(%)를 5~40 범위로 보정합니다. */
    fun clampOpacity(value: Int?): Int =
        (value ?: DEFAULT_OPACITY).coerceIn(MIN_OPACITY, MAX_OPACITY)

    /** 모드별 기본 투명도 — 내 사진은 15%, 그 외에는 10%. */
    fun defaultOpacityFor(mode: String): Int =
        if (normalizeMode(mode) == MODE_PHOTO) PHOTO_DEFAULT_OPACITY else DEFAULT_OPACITY

    /**
     * 기준 투명도(10%)에서의 워터마크 알파를 선택한 투명도에 맞게 조정합니다.
     * 예: opacity=5 → 절반, opacity=10 → 그대로, opacity=40 → 4배(최대 255).
     */
    fun watermarkAlpha(baseAlpha: Int, opacityPercent: Int): Int =
        ((baseAlpha.toLong() * clampOpacity(opacityPercent)) / DEFAULT_OPACITY)
            .toInt().coerceIn(0, 255)

    /** 내 사진에 적용할 0~255 알파값. (5% → 12, 40% → 102) */
    fun photoAlpha(opacityPercent: Int): Int =
        Math.round(clampOpacity(opacityPercent) * 255.0 / 100.0).toInt().coerceIn(0, 255)

    /** 원본 길이의 긴 변을 maxPx 이하로 줄이는 축소 비율(1.0 = 원본 그대로). */
    fun photoScale(srcW: Int, srcH: Int, maxPx: Int = MAX_PHOTO_PX): Float {
        val longest = maxOf(srcW, srcH)
        if (longest <= 0 || maxPx <= 0 || longest <= maxPx) return 1f
        return maxPx.toFloat() / longest
    }

    /** BitmapFactory inSampleSize 후보 (2의 거듭제곱). */
    fun sampleSizeFor(srcW: Int, srcH: Int, maxPx: Int = MAX_PHOTO_PX): Int {
        var sample = 1
        if (srcW <= 0 || srcH <= 0 || maxPx <= 0) return sample
        while (maxOf(srcW, srcH) / (sample * 2) >= maxPx) sample *= 2
        return sample
    }

    data class Crop(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width: Int get() = right - left
        val height: Int get() = bottom - top
    }

    /**
     * centerCrop: 원본(srcW×srcH)을 대상 칸(dstW×dstH)에 꽉 차게 채우는 중앙 크롭 영역.
     * 긴 쪽을 잘라내고 남는 영역은 가운데 정렬합니다.
     */
    fun centerCrop(srcW: Int, srcH: Int, dstW: Int, dstH: Int): Crop {
        if (srcW <= 0 || srcH <= 0 || dstW <= 0 || dstH <= 0) {
            return Crop(0, 0, maxOf(srcW, 1), maxOf(srcH, 1))
        }
        val srcRatio = srcW.toDouble() / srcH
        val dstRatio = dstW.toDouble() / dstH
        return if (srcRatio > dstRatio) {
            // 원본이 더 넓다 → 좌우를 자름
            val cw = (srcH * dstRatio).toInt().coerceIn(1, srcW)
            val l = (srcW - cw) / 2
            Crop(l, 0, l + cw, srcH)
        } else {
            // 원본이 더 길다 → 위아래를 자름
            val ch = (srcW / dstRatio).toInt().coerceIn(1, srcH)
            val t = (srcH - ch) / 2
            Crop(0, t, srcW, t + ch)
        }
    }
}
