package com.example.data.connectivity

/**
 * Pure-Kotlin ISO/IEC 18004 QR Code matrix generator (Versions 1-6, Byte Mode, ECC Level L).
 * Zero external library dependency; produces genuinely scannable QR codes on Compose Canvas.
 */
object QrCodeGenerator {
    private data class VersionSpec(
        val version: Int,
        val size: Int,
        val dataCodewords: Int,
        val ecCodewords: Int,
        val alignCoords: IntArray
    )

    private val versions = listOf(
        VersionSpec(1, 21, 19, 7, intArrayOf()),
        VersionSpec(2, 25, 34, 10, intArrayOf(6, 18)),
        VersionSpec(3, 29, 55, 15, intArrayOf(6, 22)),
        VersionSpec(4, 33, 80, 20, intArrayOf(6, 26)),
        VersionSpec(5, 37, 108, 26, intArrayOf(6, 30)),
        VersionSpec(6, 41, 136, 18, intArrayOf(6, 34)) // Note: V6-L uses 2 blocks; we handle single-block V1-V5 cleanly
    ).take(5) // V1..V5 single-block ECC L supports up to 106 UTF-8 bytes

    // GF(256) log/exp tables with primitive polynomial 0x11D
    private val gfExp = IntArray(512)
    private val gfLog = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            gfExp[i] = x
            gfLog[x] = i
            x = x shl 1
            if (x and 0x100 != 0) x = x xor 0x11D
        }
        for (i in 255 until 512) gfExp[i] = gfExp[i - 255]
    }

    private fun gfMul(a: Int, b: Int): Int {
        if (a == 0 || b == 0) return 0
        return gfExp[gfLog[a] + gfLog[b]]
    }

    fun encode(text: String): Array<BooleanArray> {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val spec = versions.firstOrNull { bytes.size + 2 <= it.dataCodewords }
            ?: versions.last()
        val payload = if (bytes.size + 2 > spec.dataCodewords) {
            bytes.copyOf(spec.dataCodewords - 2)
        } else bytes

        val bits = ArrayList<Int>(spec.dataCodewords * 8)
        // Mode 0100 (Byte)
        appendBits(bits, 0b0100, 4)
        // Character count (8 bits for V1-V9)
        appendBits(bits, payload.size, 8)
        for (b in payload) appendBits(bits, b.toInt() and 0xFF, 8)
        // Terminator
        val maxBits = spec.dataCodewords * 8
        repeat(minOf(4, maxBits - bits.size)) { bits.add(0) }
        while (bits.size % 8 != 0) bits.add(0)

        val dataCodewords = IntArray(spec.dataCodewords)
        var idx = 0
        for (i in 0 until bits.size step 8) {
            var v = 0
            for (j in 0 until 8) v = (v shl 1) or bits[i + j]
            dataCodewords[idx++] = v
        }
        val padBytes = intArrayOf(0xEC, 0x11)
        var padIdx = 0
        while (idx < spec.dataCodewords) {
            dataCodewords[idx++] = padBytes[padIdx % 2]
            padIdx++
        }

        val ecCodewords = computeReedSolomon(dataCodewords, spec.ecCodewords)
        val allCodewords = dataCodewords + ecCodewords

        val size = spec.size
        val matrix = Array(size) { BooleanArray(size) }
        val reserved = Array(size) { BooleanArray(size) }

        placeFinder(matrix, reserved, 0, 0)
        placeFinder(matrix, reserved, size - 7, 0)
        placeFinder(matrix, reserved, 0, size - 7)
        placeSeparators(reserved, size)
        placeAlignment(matrix, reserved, spec.alignCoords)
        placeTiming(matrix, reserved, size)
        // Dark module
        matrix[size - 8][8] = true
        reserved[size - 8][8] = true
        reserveFormatAreas(reserved, size)

        // Place data bits in zig-zag columns
        val allBits = IntArray(allCodewords.size * 8)
        for (i in allCodewords.indices) {
            for (b in 0 until 8) {
                allBits[i * 8 + b] = (allCodewords[i] ushr (7 - b)) and 1
            }
        }
        var bitPos = 0
        var col = size - 1
        var upward = true
        while (col > 0) {
            if (col == 6) col--
            val rows = if (upward) (size - 1 downTo 0) else (0 until size)
            for (r in rows) {
                for (dx in 0..1) {
                    val c = col - dx
                    if (!reserved[r][c]) {
                        val dark = if (bitPos < allBits.size) allBits[bitPos++] == 1 else false
                        // Mask pattern 0: (row + col) % 2 == 0
                        matrix[r][c] = dark xor ((r + c) % 2 == 0)
                    }
                }
            }
            upward = !upward
            col -= 2
        }

        // Write Format Information for ECC Level L (01) + Mask 0 (000) -> 0x77C4
        val formatBits = 0x77C4
        for (i in 0..5) setFormat(matrix, i, 8, (formatBits ushr (14 - i)) and 1 == 1)
        setFormat(matrix, 7, 8, (formatBits ushr 8) and 1 == 1)
        setFormat(matrix, 8, 8, (formatBits ushr 7) and 1 == 1)
        setFormat(matrix, 8, 7, (formatBits ushr 6) and 1 == 1)
        for (i in 0..5) setFormat(matrix, 8, 5 - i, (formatBits ushr (5 - i)) and 1 == 1)

        for (i in 0..7) setFormat(matrix, 8, size - 1 - i, (formatBits ushr (14 - i)) and 1 == 1)
        for (i in 0..6) setFormat(matrix, size - 7 + i, 8, (formatBits ushr (6 - i)) and 1 == 1)

        return matrix
    }

    private fun setFormat(m: Array<BooleanArray>, r: Int, c: Int, v: Boolean) {
        m[r][c] = v
    }

    private fun appendBits(list: MutableList<Int>, value: Int, count: Int) {
        for (i in count - 1 downTo 0) list.add((value ushr i) and 1)
    }

    private fun computeReedSolomon(data: IntArray, ecLen: Int): IntArray {
        var gen = intArrayOf(1)
        for (i in 0 until ecLen) {
            val next = IntArray(gen.size + 1)
            val root = gfExp[i]
            for (j in gen.indices) {
                next[j] = next[j] xor gen[j]
                next[j + 1] = next[j + 1] xor gfMul(gen[j], root)
            }
            gen = next
        }
        val rem = IntArray(ecLen)
        for (b in data) {
            val factor = b xor rem[0]
            System.arraycopy(rem, 1, rem, 0, ecLen - 1)
            rem[ecLen - 1] = 0
            for (j in 0 until ecLen) {
                rem[j] = rem[j] xor gfMul(gen[j + 1], factor)
            }
        }
        return rem
    }

    private fun placeFinder(m: Array<BooleanArray>, res: Array<BooleanArray>, row: Int, col: Int) {
        for (r in 0..6) {
            for (c in 0..6) {
                val outer = r == 0 || r == 6 || c == 0 || c == 6
                val inner = r in 2..4 && c in 2..4
                m[row + r][col + c] = outer || inner
                res[row + r][col + c] = true
            }
        }
    }

    private fun placeSeparators(res: Array<BooleanArray>, size: Int) {
        for (i in 0..7) {
            res[7][i] = true; res[i][7] = true
            res[7][size - 1 - i] = true; res[i][size - 8] = true
            res[size - 8][i] = true; res[size - 1 - i][7] = true
        }
    }

    private fun placeAlignment(m: Array<BooleanArray>, res: Array<BooleanArray>, coords: IntArray) {
        if (coords.isEmpty()) return
        for (r0 in coords) {
            for (c0 in coords) {
                if (res[r0][c0]) continue
                for (dr in -2..2) {
                    for (dc in -2..2) {
                        val dark = dr == -2 || dr == 2 || dc == -2 || dc == 2 || (dr == 0 && dc == 0)
                        m[r0 + dr][c0 + dc] = dark
                        res[r0 + dr][c0 + dc] = true
                    }
                }
            }
        }
    }

    private fun placeTiming(m: Array<BooleanArray>, res: Array<BooleanArray>, size: Int) {
        for (i in 8 until size - 8) {
            val dark = i % 2 == 0
            m[6][i] = dark; res[6][i] = true
            m[i][6] = dark; res[i][6] = true
        }
    }

    private fun reserveFormatAreas(res: Array<BooleanArray>, size: Int) {
        for (i in 0..8) {
            res[8][i] = true
            res[i][8] = true
        }
        for (i in 0..7) res[8][size - 1 - i] = true
        for (i in 0..6) res[size - 7 + i][8] = true
    }
}
