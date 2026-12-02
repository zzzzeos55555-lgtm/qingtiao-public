package com.qingtiao.app

import android.graphics.Bitmap

object ScreenCaptureBridge {
    private val lock = Any()
    private var latestBitmap: Bitmap? = null
    private var latestAt = 0L

    @Volatile
    var isActive: Boolean = false
        private set

    fun setActive(active: Boolean) {
        isActive = active
        if (!active) clearFrame()
    }

    fun updateFrame(bitmap: Bitmap) {
        synchronized(lock) {
            latestBitmap?.recycle()
            latestBitmap = bitmap
            latestAt = System.currentTimeMillis()
        }
    }

    fun snapshot(): Bitmap? = synchronized(lock) {
        if (System.currentTimeMillis() - latestAt > FRAME_MAX_AGE_MS) return null
        latestBitmap?.copy(Bitmap.Config.ARGB_8888, false)
    }

    fun snapshotSince(notBefore: Long, maxAgeMs: Long = FRAME_MAX_AGE_MS): Bitmap? = synchronized(lock) {
        val now = System.currentTimeMillis()
        if (latestAt < notBefore || now - latestAt > maxAgeMs) return null
        latestBitmap?.copy(Bitmap.Config.ARGB_8888, false)
    }

    fun clearFrame() = synchronized(lock) {
        latestBitmap?.recycle()
        latestBitmap = null
        latestAt = 0L
    }

    private const val FRAME_MAX_AGE_MS = 1_500L
}