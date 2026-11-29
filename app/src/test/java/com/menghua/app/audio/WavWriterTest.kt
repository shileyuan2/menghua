package com.menghua.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files

class WavWriterTest {

    @Test
    fun writesValidWavHeader() {
        val file = Files.createTempFile("menghua", ".wav").toFile()
        try {
            val writer = WavWriter(file, 16000)
            val frame = ShortArray(100) { 1000 }
            writer.write(frame, 100)
            writer.close()

            val bytes = file.readBytes()
            assertEquals(44 + 200, bytes.size)

            val header = String(bytes, 0, 4, Charsets.US_ASCII)
            assertEquals("RIFF", header)
            assertEquals("WAVE", String(bytes, 8, 4, Charsets.US_ASCII))

            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(bytes.size - 8, buffer.getInt(4))
            assertEquals(1, buffer.getShort(20).toInt()) // PCM
            assertEquals(1, buffer.getShort(22).toInt()) // 单声道
            assertEquals(16000, buffer.getInt(24))
            assertEquals(200, buffer.getInt(40))
        } finally {
            file.delete()
        }
    }

    @Test
    fun silentFileStillHasHeaderOnly() {
        val file = Files.createTempFile("menghua", ".wav").toFile()
        try {
            val writer = WavWriter(file, 16000)
            writer.close()
            assertTrue(file.exists())
            assertEquals(44, file.readBytes().size)
        } finally {
            file.delete()
        }
    }
}
