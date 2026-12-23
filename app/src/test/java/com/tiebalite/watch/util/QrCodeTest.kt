package com.tiebalite.watch.util

import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Test

class QrCodeTest {
    private fun rows(qr: QrCode): List<String> = (0 until qr.size).map { y ->
        buildString {
            for (x in 0 until qr.size) append(if (qr.getModule(x, y)) '1' else '0')
        }
    }

    private fun matrixSha256(qr: QrCode): String {
        val matrix = rows(qr).joinToString(separator = "\n", postfix = "\n")
        return MessageDigest.getInstance("SHA-256")
            .digest(matrix.toByteArray(Charsets.US_ASCII))
            .joinToString("") { "%02x".format(it) }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsPayloadThatExceedsVersionTenCapacity() {
        QrCode.encodeText("A".repeat(300), QrCode.Ecc.LOW)
    }

    @Test
    fun versionTwoLowMatchesIndependentMaskZeroGolden() {
        val expected = listOf(
            "1111111001001001101111111",
            "1000001000111101001000001",
            "1011101011101001001011101",
            "1011101001110000001011101",
            "1011101000100001101011101",
            "1000001001000101101000001",
            "1111111010101010101111111",
            "0000000011101101000000000",
            "1110111110110110011000100",
            "1110100010110110001100001",
            "0100111011000010101110111",
            "1010000010010100111110010",
            "1100111100001111101101011",
            "0011010000011010011101001",
            "1011111010011110110110111",
            "0110000000101101011101010",
            "1011011100111111111111000",
            "0000000011110010100011111",
            "1111111011101011101010011",
            "1000001010010101100011000",
            "1011101011110110111110000",
            "1011101000100011110010100",
            "1011101011101011110011001",
            "1000001011010100110011010",
            "1111111011010110111100011"
        )
        val qr = QrCode.encodeText("http://192.168.1.100:8888", QrCode.Ecc.LOW)

        assertEquals(2, qr.version)
        assertEquals(expected, rows(qr))
    }

    @Test
    fun lowErrorCorrectionMatchesIndependentMultiBlockAndVersionGoldens() {
        val v6 = QrCode.encodeText("a".repeat(110), QrCode.Ecc.LOW)
        val v7 = QrCode.encodeText("a".repeat(140), QrCode.Ecc.LOW)
        val v10 = QrCode.encodeText("a".repeat(270), QrCode.Ecc.LOW)

        assertEquals(6, v6.version)
        assertEquals("8161f4c44730746ed6efd86fe1801c9ee5067286c3161270cb1b9c4cf8fc9656", matrixSha256(v6))
        assertEquals(7, v7.version)
        assertEquals("84890eeec9a3af27068600a56f9d43cea115f94a706cb9a56d9cb44e683886a5", matrixSha256(v7))
        assertEquals(10, v10.version)
        assertEquals("7a28bcffa70e51660dc14cedca4b27b25cc35d806a0e6763cd01097bbe3cc031", matrixSha256(v10))
    }

    @Test
    fun mediumQuartileAndHighErrorCorrectionMatchIndependentBlockGoldens() {
        val medium = QrCode.encodeText("a".repeat(45), QrCode.Ecc.MEDIUM)
        val quartile = QrCode.encodeText("a".repeat(30), QrCode.Ecc.QUARTILE)
        val high = QrCode.encodeText("a".repeat(20), QrCode.Ecc.HIGH)

        assertEquals(4, medium.version)
        assertEquals("4321c5c4cab251523b0dc750aa05ddd7e39f5945647a0371d202909af33fc6e1", matrixSha256(medium))
        assertEquals(3, quartile.version)
        assertEquals("ff1a78ded4ddb1ca3217ce98e606dcd65b6d1f0258b051ff324d90297602d0f2", matrixSha256(quartile))
        assertEquals(3, high.version)
        assertEquals("5e38490b6c5fa626a5f135095cc75e6ca533bae984a33fbd87e7cb393d6d25fa", matrixSha256(high))
    }

    @Test
    fun unicodeBytePayloadMatchesUtf8EciGolden() {
        val qr = QrCode.encodeText("贴吧🙂", QrCode.Ecc.LOW)

        assertEquals(1, qr.version)
        assertEquals("7c605052b9f3468efbe155a0b1db26a570dc497d978295937aad71b9c484cba2", matrixSha256(qr))
    }
}
