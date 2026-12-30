package com.nuvio.tv.core.server

import fi.iki.elonen.NanoHTTPD
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * The page a phone opens to set something up on the TV. Everyone on the network can reach the
 * port, so everything sits behind a code that only the TV's screen shows, as part of the address.
 * The code is new each time the page is opened.
 */
abstract class PhoneSetupServer(port: Int) : NanoHTTPD(port) {
    private val code = SecureRandom().let { random ->
        String(CharArray(CODE_LENGTH) { CODE_LETTERS[random.nextInt(CODE_LETTERS.length)] })
    }

    fun address(ip: String): String = "http://$ip:$listeningPort/$code"

    /** Answers a request that had the code. [uri] is the path after it, and starts with "/". */
    internal abstract fun respond(session: IHTTPSession, uri: String = session.uri): Response

    final override fun serve(session: IHTTPSession): Response {
        val path = session.uri.orEmpty().removePrefix("/")
        val response = when {
            !isCode(path.substringBefore('/')) ->
                newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Scan the code on your TV again.")
            !hasReadableBody(session) ->
                newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Request too large.")
            else -> respond(session, "/" + path.substringAfter('/', ""))
        }
        // An unread body would be taken for the next request on the same connection.
        if (response.status != Response.Status.OK) response.closeConnection(true)
        response.addHeader("Cache-Control", "no-store")
        response.addHeader("Referrer-Policy", "no-referrer")
        response.addHeader("X-Content-Type-Options", "nosniff")
        response.addHeader("X-Frame-Options", "DENY")
        return response
    }

    /** The pages ask for "/api/..." and "/logo.png"; those need the code in front too. */
    protected fun page(html: String): Response = newFixedLengthResponse(
        Response.Status.OK,
        "text/html; charset=utf-8",
        html.replace(OWN_PATH) { it.groupValues[1] + "/" + code + it.groupValues[2] }
    )

    private fun isCode(text: String) =
        MessageDigest.isEqual(text.lowercase().toByteArray(), code.toByteArray())

    private fun hasReadableBody(session: IHTTPSession): Boolean {
        if (session.headers["transfer-encoding"] != null) return false
        val length = session.headers["content-length"] ?: return true
        return length.toLongOrNull() in 0..MAX_BODY_BYTES
    }

    private companion object {
        const val CODE_LENGTH = 8
        const val CODE_LETTERS = "abcdefghjkmnpqrstuvwxyz23456789"
        const val MAX_BODY_BYTES = 8L * 1024 * 1024
        val OWN_PATH = Regex("""(['"`])(/api/|/logo\.png)""")
    }
}
