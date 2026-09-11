package com.tiebalite.watch.network

import java.util.zip.CRC32

object CuidGenerator {
    fun generate(deviceId: String): String {
        val md5 = SignUtils.md5("com.baidu$deviceId").uppercase()
        return "$md5|V${base32(helios(md5.toByteArray(Charsets.US_ASCII)))}"
    }

    private fun helios(input: ByteArray): ByteArray {
        var state = 0xFFFFFFFFFFL
        val working = ByteArray(input.size + 25)
        input.copyInto(working)
        fun stateBytes() = ByteArray(5) { ((state ushr (it * 8)) and 0xff).toByte() }
        stateBytes().copyInto(working, input.size)
        val configs = arrayOf(Triple(false, 8, false), Triple(true, 0, true), Triple(true, 1, true), Triple(false, 7, true))
        configs.forEachIndexed { index, (xx, start, xor) ->
            val length = input.size + (index + 1) * 5
            val hash = if (xx) xxHash32(working, length) else CRC32().run { update(working, 0, length); value.toInt() }
            val mask = (0xffffffffL shl start) and 0xFFFFFFFFFFL
            val current = (state and mask) ushr start
            val next = if (xor) current xor hash.toUInt().toLong() else current and hash.toUInt().toLong()
            state = ((state and mask.inv()) or (next shl start)) and 0xFFFFFFFFFFL
            stateBytes().copyInto(working, length)
        }
        return stateBytes()
    }

    private fun base32(bytes: ByteArray): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val b = IntArray(5) { bytes[it].toInt() and 0xff }
        val values = intArrayOf(
            (b[0] ushr 3) and 31, ((b[0] and 7) shl 2) or ((b[1] ushr 6) and 3), (b[1] ushr 1) and 31,
            ((b[1] and 1) shl 4) or ((b[2] ushr 4) and 15), ((b[2] and 15) shl 1) or ((b[3] ushr 7) and 1),
            (b[3] ushr 2) and 31, ((b[3] and 3) shl 3) or ((b[4] ushr 5) and 7), b[4] and 31,
        )
        return values.joinToString("") { alphabet[it].toString() }
    }

    private fun xxHash32(bytes: ByteArray, length: Int): Int {
        val p1 = 0x9E3779B1u; val p2 = 0x85EBCA77u; val p3 = 0xC2B2AE3Du
        val p4 = 0x27D4EB2Fu; val p5 = 0x165667B1u
        fun read(offset: Int): UInt = (bytes[offset].toUInt() and 0xffu) or
            ((bytes[offset + 1].toUInt() and 0xffu) shl 8) or
            ((bytes[offset + 2].toUInt() and 0xffu) shl 16) or
            ((bytes[offset + 3].toUInt() and 0xffu) shl 24)
        fun round(acc: UInt, value: UInt) = (acc + value * p2).rotateLeft(13) * p1
        var pos = 0
        var hash: UInt
        if (length > 16) {
            var v1 = p1 + p2; var v2 = p2; var v3 = 0u; var v4 = 0u - p1
            while (pos <= length - 16) {
                v1 = round(v1, read(pos)); v2 = round(v2, read(pos + 4))
                v3 = round(v3, read(pos + 8)); v4 = round(v4, read(pos + 12)); pos += 16
            }
            hash = v1.rotateLeft(1) + v2.rotateLeft(7) + v3.rotateLeft(12) + v4.rotateLeft(18)
        } else hash = p5
        hash += length.toUInt()
        while (pos <= length - 4) { hash = (hash + read(pos) * p3).rotateLeft(17) * p4; pos += 4 }
        while (pos < length) { hash = (hash + (bytes[pos].toUInt() and 0xffu) * p5).rotateLeft(11) * p1; pos++ }
        hash = (hash xor (hash shr 15)) * p2
        hash = (hash xor (hash shr 13)) * p3
        return (hash xor (hash shr 16)).toInt()
    }

    private fun UInt.rotateLeft(bits: Int): UInt = (this shl bits) or (this shr (32 - bits))
}
