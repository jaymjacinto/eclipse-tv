package com.nuvio.tv.core.logging

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

fun String?.rawForLog(): String = if (this == null) "(null)" else "[redacted]"

fun String?.urlForLog(): String = rawForLog()

/** Only the server: the rest of an addon's or stream's address can hold a key. */
fun String?.hostForLog(): String =
    if (this == null) "(null)" else toHttpUrlOrNull()?.host ?: "[redacted]"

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
