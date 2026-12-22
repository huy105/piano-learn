package com.example.pianoapp.analysis

import kotlin.math.roundToLong

/**
 * Ghi JSON từ [Map], [List], chuỗi, số, boolean và null, để `core` không cần thư viện JSON.
 * Số thực làm tròn 2 chữ số; mỗi phần tử của mảng nằm trên một dòng để người đọc được.
 */
internal object Json {

    fun write(value: Any?): String = StringBuilder().also { append(it, value) }.toString()

    private fun append(out: StringBuilder, value: Any?) {
        when (value) {
            null -> out.append("null")
            is Boolean, is Int, is Long -> out.append(value)
            is Double -> if (value.isNaN() || value.isInfinite()) out.append("null") else appendDouble(out, value)
            is Map<*, *> -> {
                out.append('{')
                value.entries.forEachIndexed { i, (k, v) ->
                    if (i > 0) out.append(',')
                    appendString(out, k.toString())
                    out.append(':')
                    append(out, v)
                }
                out.append('}')
            }
            is List<*> -> {
                out.append('[')
                value.forEachIndexed { i, item ->
                    if (i > 0) out.append(',')
                    out.append('\n')
                    append(out, item)
                }
                out.append(']')
            }
            else -> appendString(out, value.toString())
        }
    }

    private fun appendDouble(out: StringBuilder, value: Double) {
        val rounded = (value * 100).roundToLong() / 100.0
        if (rounded == Math.floor(rounded)) out.append(rounded.toLong()) else out.append(rounded)
    }

    private fun appendString(out: StringBuilder, s: String) {
        out.append('"')
        for (c in s) {
            when {
                c == '"' -> out.append("\\\"")
                c == '\\' -> out.append("\\\\")
                c == '\n' -> out.append("\\n")
                c < ' ' -> out.append("\\u%04x".format(c.code))
                else -> out.append(c)
            }
        }
        out.append('"')
    }
}
