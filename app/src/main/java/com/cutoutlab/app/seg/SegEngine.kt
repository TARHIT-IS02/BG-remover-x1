package com.cutoutlab.app.seg

import android.graphics.Bitmap

enum class EngineId(val displayName: String) {
    ML_KIT("ML Kit"),
    MODNET("MODNet"),
    EDGESAM("EdgeSAM"),
    U2NETP("U2NetP")
}

data class MaskResult(
    val alphaMask: ByteArray,
    val width: Int,
    val height: Int,
    val inferenceMs: Long,
    val loadMs: Long
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MaskResult) return false
        return width == other.width &&
            height == other.height &&
            inferenceMs == other.inferenceMs &&
            loadMs == other.loadMs &&
            alphaMask.contentEquals(other.alphaMask)
    }

    override fun hashCode(): Int {
        var result = alphaMask.contentHashCode()
        result = 31 * result + width
        result = 31 * result + height
        result = 31 * result + inferenceMs.hashCode()
        result = 31 * result + loadMs.hashCode()
        return result
    }
}

interface SegEngine {
    val name: String
    suspend fun isAvailable(): Boolean
    suspend fun load()
    suspend fun segment(src: Bitmap): MaskResult
    fun close()
}
