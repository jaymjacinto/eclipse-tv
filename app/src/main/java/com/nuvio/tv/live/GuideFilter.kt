package com.nuvio.tv.live

import java.io.InputStream

/**
 * Leaves out programmes that are over or more than two days away before the XML reader sees them.
 * They are most of a large guide, and finding their end is far cheaper than parsing them. Anything
 * with a time this doesn't recognise goes through, so [guide] still decides about it.
 */
internal class CurrentShows(private val input: InputStream, private val now: Long) : InputStream() {
    private var buffer = ByteArray(1 shl 17)
    private var pos = 0
    private var size = 0
    private var ready = 0      // Bytes before this one can be handed over.
    private var skipping = false
    private var ended = false

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 255
    }
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        while (pos == ready) if (!advance()) return -1
        val n = minOf(len, ready - pos)
        System.arraycopy(buffer, pos, b, off, n)
        pos += n
        return n
    }
    override fun close() = input.close()

    private fun fill(): Boolean {
        if (ended) return false
        if (pos > 0) {
            System.arraycopy(buffer, pos, buffer, 0, size - pos)
            size -= pos; ready -= pos; pos = 0
        }
        val n = input.read(buffer, size, buffer.size - size)
        if (n < 0) ended = true else size += n
        return !ended
    }

    /** What was held back still has to be looked at once the input ends. */
    private fun more(): Boolean {
        if (ended) return false
        fill()
        return true
    }

    /** Finds more to hand over, or drops more. False at the end. Only called with pos == ready. */
    private fun advance(): Boolean {
        if (skipping) {
            val end = find(CLOSE, pos)
            if (end >= 0) { pos = end + CLOSE.size; skipping = false }
            else pos = maxOf(pos, size - CLOSE.size + 1)
            ready = pos
            return end >= 0 || more()
        }
        val open = find(OPEN, pos)
        if (open < 0) {
            // Hold back a few bytes: they can be the start of the next programme.
            ready = if (ended) size else maxOf(pos, size - OPEN.size + 1)
            return ready > pos || more()
        }
        if (open > pos) { ready = open; return true }
        var close = pos + OPEN.size
        while (close < size && buffer[close] != GT) close++
        if (close == size) {
            if (size - pos < buffer.size && fill()) return true
            ready = size
            return size > pos
        }
        ready = close + 1
        if (outside(pos + OPEN.size, close)) {
            skipping = buffer[close - 1] != SLASH
            pos = ready
        }
        return true
    }

    private fun find(word: ByteArray, from: Int): Int {
        val last = size - word.size
        var i = from
        while (i <= last) {
            if (buffer[i] == LT) {
                var k = 1
                while (k < word.size && buffer[i + k] == word[k]) k++
                if (k == word.size) return i
            }
            i++
        }
        return -1
    }

    // The same rule as in guide().
    private fun outside(from: Int, until: Int): Boolean {
        val start = time(START, from, until)
        val end = time(STOP, from, until)
        if (start == NONE || end == NONE) return false
        return !(start < now + 2*DAY && end > now - 2*HALF && end > start)
    }
    private fun time(name: ByteArray, from: Int, until: Int): Long {
        var i = from
        while (i + name.size < until) {
            var k = 0
            while (k < name.size && buffer[i + k] == name[k]) k++
            if (k == name.size && (buffer[i - 1] <= 32 || i == from)) {
                val quote = buffer[i + k]
                val first = i + k + 1
                var last = first
                while (last < until && buffer[last] != quote) last++
                return if (quote == DOUBLE || quote == SINGLE) moment(first, last) else NONE
            }
            i++
        }
        return NONE
    }
    /** 20261230120000 with nothing after it, or with an offset such as +0100. */
    private fun moment(from: Int, until: Int): Long {
        val length = until - from
        if (length != 14 && length != 20) return NONE
        fun number(at: Int, count: Int): Int {
            var n = 0
            for (i in from + at until from + at + count) {
                val d = buffer[i] - 48
                if (d !in 0..9) return -1
                n = n * 10 + d
            }
            return n
        }
        val year = number(0, 4); val month = number(4, 2); val day = number(6, 2)
        val hour = number(8, 2); val minute = number(10, 2); val second = number(12, 2)
        if (year !in 1970..2200 || month !in 1..12 || day !in 1..28 && !(day in 29..31 && real(year, month, day)) ||
            hour !in 0..23 || minute !in 0..59 || second !in 0..59) return NONE
        var offset = 0
        if (length == 20) {
            val sign = buffer[from + 15]
            val h = number(16, 2); val m = number(18, 2)
            if (buffer[from + 14] != SPACE || sign != PLUS && sign != MINUS || h !in 0..23 || m !in 0..59) return NONE
            offset = (h * 60 + m) * if (sign == PLUS) 1 else -1
        }
        // Days since 1970, counting years from March so that a leap day comes last.
        val y = if (month <= 2) year - 1 else year
        val days = 365L * y + y / 4 - y / 100 + y / 400 + (153 * ((month + 9) % 12) + 2) / 5 + day - 1 - 719468
        return ((days * 24 + hour) * 60 + minute - offset) * 60_000 + second * 1000
    }
    private fun real(year: Int, month: Int, day: Int) = day <= when (month) {
        2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }

    private companion object {
        const val NONE = Long.MIN_VALUE
        const val LT = '<'.code.toByte()
        const val GT = '>'.code.toByte()
        const val SLASH = '/'.code.toByte()
        const val SPACE = ' '.code.toByte()
        const val PLUS = '+'.code.toByte()
        const val MINUS = '-'.code.toByte()
        const val DOUBLE = '"'.code.toByte()
        const val SINGLE = '\''.code.toByte()
        val OPEN = "<programme ".toByteArray()
        val CLOSE = "</programme>".toByteArray()
        val START = "start=".toByteArray()
        val STOP = "stop=".toByteArray()
    }
}
