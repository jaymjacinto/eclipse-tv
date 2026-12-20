package com.nuvio.tv.core.logging

fun String?.rawForLog(): String = if (this == null) "(null)" else "[redacted]"

fun String?.urlForLog(): String = rawForLog()

@Suppress("UNUSED_PARAMETER")
fun String?.bodySnippetForLog(maxLength: Int = Int.MAX_VALUE): String = rawForLog()

fun Throwable.diagnosticSummary(): String {
    val parts = mutableListOf<String>()
    var current: Throwable? = this
    while (current != null && parts.size < 6) {
        val name = current.javaClass.simpleName.ifBlank { current.javaClass.name }
        parts.add(name)
        current = current.cause
    }
    return parts.joinToString(" <- ")
}
