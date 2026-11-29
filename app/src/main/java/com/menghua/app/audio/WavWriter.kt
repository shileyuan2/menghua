package com.menghua.app.audio

import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

/**
 * 流式写入 16bit 单声道 PCM 的 WAV 文件，关闭时回填文件头长度。
 */
class WavWriter(private val file: File, private val sampleRate: Int = 16000) {

    private val out: FileOutputStream
    private var dataBytes: Long = 0
    private var closed = false

    init {
        file.parentFile?.mkdirs()
        out = FileOutputStream(file)
        out.write(header())
    }

    @Synchronized
    fun write(samples: ShortArray, count: Int) {
        if (closed || count <= 0) return
        val bytes = ByteArray(count * 2)
        for (i in 0 until count) {
            val v = samples[i].toInt()
            bytes[i * 2] = (v and 0xFF).toByte()
            bytes[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
        }
        out.write(bytes)
        dataBytes += count * 2
    }

    @Synchronized
    fun close() {
        if (closed) return
        closed = true
        runCatching { out.flush() }
        runCatching { out.close() }
        runCatching { patchHeader() }
    }

    fun sizeBytes(): Long = dataBytes

    private fun header(): ByteArray {
        val byteRate = sampleRate * 2
        val header = ByteArray(44)
        writeAscii(header, 0, "RIFF")
        writeInt(header, 4, 36)
        writeAscii(header, 8, "WAVE")
        writeAscii(header, 12, "fmt ")
        writeInt(header, 16, 16)
        writeShort(header, 20, 1)
        writeShort(header, 22, 1)
        writeInt(header, 24, sampleRate)
        writeInt(header, 28, byteRate)
        writeShort(header, 32, 2)
        writeShort(header, 34, 16)
        writeAscii(header, 36, "data")
        writeInt(header, 40, 0)
        return header
    }

    private fun patchHeader() {
        if (!file.exists()) return
        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(4)
            writeIntLe(raf, (36 + dataBytes).toInt())
            raf.seek(40)
            writeIntLe(raf, dataBytes.toInt())
        }
    }

    private fun writeAscii(target: ByteArray, offset: Int, text: String) {
        for (i in text.indices) target[offset + i] = text[i].code.toByte()
    }

    private fun writeInt(target: ByteArray, offset: Int, value: Int) {
        target[offset] = (value and 0xFF).toByte()
        target[offset + 1] = ((value shr 8) and 0xFF).toByte()
        target[offset + 2] = ((value shr 16) and 0xFF).toByte()
        target[offset + 3] = ((value shr 24) and 0xFF).toByte()
    }

    private fun writeShort(target: ByteArray, offset: Int, value: Int) {
        target[offset] = (value and 0xFF).toByte()
        target[offset + 1] = ((value shr 8) and 0xFF).toByte()
    }

    private fun writeIntLe(raf: RandomAccessFile, value: Int) {
        raf.write(byteArrayOf(
            (value and 0xFF).toByte(),
            ((value shr 8) and 0xFF).toByte(),
            ((value shr 16) and 0xFF).toByte(),
            ((value shr 24) and 0xFF).toByte()
        ))
    }
}
