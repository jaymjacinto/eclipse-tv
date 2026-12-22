package com.nuvio.tv.core.image

/** Reserve before launching. Synchronous HTTP calls bypass OkHttp's async dispatcher limits.
 * A stale image skipped at capacity stays usable and can be checked on the next read. */
internal class RevalidationWindow(private val cooldownMs: Long, private val parallelism: Int = 3,
                                  private val capacity: Int = 1024) {
    private val pending = HashSet<String>()
    private val completed = LinkedHashMap<String, Long>()
    @Synchronized fun tryStart(url: String, now: Long = System.nanoTime() / 1_000_000L): Boolean {
        if (pending.size >= parallelism || url in pending) return false
        completed[url]?.let { if (now - it < cooldownMs) return false }
        completed.remove(url)
        return pending.add(url)
    }
    @Synchronized fun finish(url: String, now: Long = System.nanoTime() / 1_000_000L) {
        if (!pending.remove(url)) return
        completed[url] = now
        if (completed.size > capacity) completed.remove(completed.keys.first())
    }
}
