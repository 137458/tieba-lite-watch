package com.tiebalite.watch.util

import kotlin.math.max

/**
 * 极简纯 Kotlin 轻量二维码 (QR Code Model 2) 生成器
 * 零第三方依赖，专为手表端配网设计，输出纯黑白二维布尔点阵。
 */
class QrCode private constructor(
    val version: Int,
    val errorCorrectionLevel: Ecc,
    private val modules: Array<BooleanArray>
) {
    val size: Int = version * 4 + 17

    enum class Ecc(internal val formatBits: Int) {
        LOW(1),
        MEDIUM(0),
        QUARTILE(3),
        HIGH(2)
    }

    fun getModule(x: Int, y: Int): Boolean {
        return x in 0 until size && y in 0 until size && modules[y][x]
    }

    companion object {
        /**
         * 将文本内容编码为二维码点阵
         */
        fun encodeText(text: String, ecc: Ecc = Ecc.LOW): QrCode {
            val bytes = text.toByteArray(Charsets.UTF_8)
            val bitBuffer = BitBuffer()
            // 模式指示符：Byte 模式 (0100)
            bitBuffer.appendBits(0x4, 4)
            // 字符计数指示符（8 位，适用于 Version 1~9）
            bitBuffer.appendBits(bytes.size, 8)
            for (b in bytes) {
                bitBuffer.appendBits(b.toInt() and 0xFF, 8)
            }

            // 寻找能容纳该数据量的最小版本（Version 1 到 10，通常 Version 2~4 足够局域网 URL）
            var selectedVersion = 1
            for (v in 1..10) {
                val dataCapBits = getNumDataCodewords(v, ecc) * 8
                if (bitBuffer.bitLength <= dataCapBits) {
                    selectedVersion = v
                    break
                }
                if (v == 10) selectedVersion = 10
            }

            val totalDataCodewords = getNumDataCodewords(selectedVersion, ecc)
            // 终止符与对齐填充
            bitBuffer.appendBits(0, (totalDataCodewords * 8 - bitBuffer.bitLength).coerceIn(0, 4))
            bitBuffer.appendBits(0, (8 - bitBuffer.bitLength % 8) % 8)
            var padByte = 0xEC
            while (bitBuffer.bitLength < totalDataCodewords * 8) {
                bitBuffer.appendBits(padByte, 8)
                padByte = if (padByte == 0xEC) 0x11 else 0xEC
            }

            // 提取数据码字
            val dataCodewords = IntArray(totalDataCodewords)
            for (i in 0 until totalDataCodewords) {
                dataCodewords[i] = bitBuffer.readByte(i)
            }

            // Reed-Solomon 纠错码字计算
            val ecCount = getNumEccCodewords(selectedVersion, ecc)
            val finalCodewords = addErrorCorrection(dataCodewords, ecCount)

            // 构建矩阵与掩模
            return buildMatrix(selectedVersion, ecc, finalCodewords)
        }

        private fun getNumDataCodewords(version: Int, ecc: Ecc): Int {
            val totalCodewords = TOTAL_CODEWORDS[version]
            val eccCodewords = getNumEccCodewords(version, ecc)
            return totalCodewords - eccCodewords
        }

        private fun getNumEccCodewords(version: Int, ecc: Ecc): Int {
            return ECC_CODEWORDS[ecc.ordinal][version]
        }

        private val TOTAL_CODEWORDS = intArrayOf(
            0, 26, 44, 70, 100, 134, 172, 196, 242, 292, 346
        )

        private val ECC_CODEWORDS = arrayOf(
            // LOW (穿戴配网主流)
            intArrayOf(0, 7, 10, 15, 20, 26, 36, 40, 48, 60, 72),
            // MEDIUM
            intArrayOf(0, 10, 16, 26, 36, 48, 64, 72, 88, 110, 130),
            // QUARTILE
            intArrayOf(0, 13, 22, 36, 52, 72, 96, 108, 132, 160, 192),
            // HIGH
            intArrayOf(0, 17, 28, 44, 64, 88, 112, 130, 156, 192, 224)
        )

        private fun addErrorCorrection(data: IntArray, ecCount: Int): IntArray {
            val rsPoly = computeReedSolomonGenerator(ecCount)
            val res = IntArray(data.size + ecCount)
            System.arraycopy(data, 0, res, 0, data.size)
            for (i in data.indices) {
                val factor = res[i]
                if (factor != 0) {
                    for (j in rsPoly.indices) {
                        res[i + j] = res[i + j] xor gfMultiply(rsPoly[j], factor)
                    }
                }
            }
            val result = IntArray(data.size + ecCount)
            System.arraycopy(data, 0, result, 0, data.size)
            System.arraycopy(res, data.size, result, data.size, ecCount)
            return result
        }

        private fun computeReedSolomonGenerator(degree: Int): IntArray {
            var poly = intArrayOf(1)
            var root = 1
            for (i in 0 until degree) {
                val next = IntArray(poly.size + 1)
                for (j in poly.indices) {
                    next[j] = next[j] xor gfMultiply(poly[j], root)
                    next[j + 1] = next[j + 1] xor poly[j]
                }
                poly = next
                root = gfMultiply(root, 0x02)
            }
            return poly
        }

        // Galois Field GF(2^8) 乘法运算 (primitive polynomial 0x11D)
        private fun gfMultiply(x: Int, y: Int): Int {
            var a = x
            var b = y
            var z = 0
            for (i in 7 downTo 0) {
                z = (z shl 1) xor (if ((z and 0x80) != 0) 0x11D else 0)
                if (((b ushr i) and 1) != 0) {
                    z = z xor a
                }
            }
            return z
        }

        private fun buildMatrix(version: Int, ecc: Ecc, codewords: IntArray): QrCode {
            val size = version * 4 + 17
            val grid = Array(size) { BooleanArray(size) }
            val isFunction = Array(size) { BooleanArray(size) }

            // 1. 放置寻象图形 (Finder patterns: 3 corners 7x7)
            fun placeFinder(x0: Int, y0: Int) {
                for (dy in -1..7) {
                    for (dx in -1..7) {
                        val x = x0 + dx
                        val y = y0 + dy
                        if (x in 0 until size && y in 0 until size) {
                            val inOuter = dx in 0..6 && (dy == 0 || dy == 6) || dy in 0..6 && (dx == 0 || dx == 6)
                            val inInner = dx in 2..4 && dy in 2..4
                            grid[y][x] = inOuter || inInner
                            isFunction[y][x] = true
                        }
                    }
                }
            }
            placeFinder(0, 0)
            placeFinder(size - 7, 0)
            placeFinder(0, size - 7)

            // 2. 放置对齐图形 (Alignment pattern, version >= 2)
            if (version >= 2) {
                val pos = ALIGNMENT_POSITIONS[version]
                for (r in pos) {
                    for (c in pos) {
                        if (isFunction[r][c]) continue
                        for (dy in -2..2) {
                            for (dx in -2..2) {
                                val x = c + dx
                                val y = r + dy
                                grid[y][x] = max(Math.abs(dx), Math.abs(dy)) != 1
                                isFunction[y][x] = true
                            }
                        }
                    }
                }
            }

            // 3. 放置定时线 (Timing patterns)
            for (i in 8 until size - 8) {
                if (!isFunction[6][i]) {
                    grid[6][i] = (i % 2 == 0)
                    isFunction[6][i] = true
                }
                if (!isFunction[i][6]) {
                    grid[i][6] = (i % 2 == 0)
                    isFunction[i][6] = true
                }
            }

            // 4. 预留格式信息区
            for (i in 0..8) {
                if (i < size) { isFunction[8][i] = true; isFunction[i][8] = true }
            }
            for (i in 0..7) {
                isFunction[8][size - 1 - i] = true
                isFunction[size - 1 - i][8] = true
            }

            // 5. 填入数据位 (锯齿形扫描)
            val bitBuffer = BitBuffer()
            for (cw in codewords) {
                bitBuffer.appendBits(cw, 8)
            }
            var bitIndex = 0
            var right = size - 1
            var upward = true
            while (right > 0) {
                if (right == 6) right-- // 跳过垂直定时线
                val rows = if (upward) (size - 1 downTo 0).toList() else (0 until size).toList()
                for (y in rows) {
                    for (x in intArrayOf(right, right - 1)) {
                        if (!isFunction[y][x]) {
                            val bit = if (bitIndex < bitBuffer.bitLength) bitBuffer.getBit(bitIndex++) else false
                            grid[y][x] = bit
                        }
                    }
                }
                upward = !upward
                right -= 2
            }

            // 6. 应用最佳掩模 (选择掩模 0: (x + y) % 2 == 0)
            val mask = 0
            for (y in 0 until size) {
                for (x in 0 until size) {
                    if (!isFunction[y][x] && (x + y) % 2 == 0) {
                        grid[y][x] = !grid[y][x]
                    }
                }
            }

            // 7. 写入格式信息 (BCH 15位编码)
            drawFormatInfo(grid, size, ecc, mask)

            return QrCode(version, ecc, grid)
        }

        private val ALIGNMENT_POSITIONS = arrayOf(
            intArrayOf(),
            intArrayOf(),
            intArrayOf(6, 18),
            intArrayOf(6, 22),
            intArrayOf(6, 26),
            intArrayOf(6, 30),
            intArrayOf(6, 34),
            intArrayOf(6, 22, 38),
            intArrayOf(6, 24, 42),
            intArrayOf(6, 26, 46),
            intArrayOf(6, 28, 50)
        )

        private fun drawFormatInfo(grid: Array<BooleanArray>, size: Int, ecc: Ecc, mask: Int) {
            val formatData = (ecc.formatBits shl 3) or mask
            var rem = formatData
            for (i in 0 until 10) {
                rem = (rem shl 1) xor (if ((rem ushr 9) != 0) 0x537 else 0)
            }
            val bits = ((formatData shl 10) or rem) xor 0x5412

            for (i in 0..5) grid[8][i] = ((bits ushr i) and 1) != 0
            grid[8][7] = ((bits ushr 6) and 1) != 0
            grid[8][8] = ((bits ushr 7) and 1) != 0
            grid[7][8] = ((bits ushr 8) and 1) != 0
            for (i in 9..14) grid[14 - i][8] = ((bits ushr i) and 1) != 0

            for (i in 0..7) grid[size - 1 - i][8] = ((bits ushr i) and 1) != 0
            for (i in 8..14) grid[8][size - 15 + i] = ((bits ushr i) and 1) != 0
            grid[size - 8][8] = true // 暗模块 (Dark module)
        }
    }

    private class BitBuffer {
        private val buffer = ArrayList<Boolean>()
        val bitLength: Int get() = buffer.size

        fun appendBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) {
                buffer.add(((value ushr i) and 1) != 0)
            }
        }

        fun getBit(index: Int): Boolean = buffer[index]

        fun readByte(byteIndex: Int): Int {
            var v = 0
            val start = byteIndex * 8
            for (i in 0 until 8) {
                if (start + i < buffer.size && buffer[start + i]) {
                    v = v or (1 shl (7 - i))
                }
            }
            return v
        }
    }
}
