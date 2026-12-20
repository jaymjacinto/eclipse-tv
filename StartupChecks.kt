package com.nuvio.tv.core.profile

fun main() {
    val solo = StartupChoice(1, listOf(1), false, false, true)
    val multi = solo.copy(ids=listOf(1,2))
    val locks = mapOf(1 to false,2 to true)
    check(solo.permits(mapOf(1 to false)))
    check(!solo.permits(locks))
    check(!solo.copy(skipSingle=false).permits(mapOf(1 to false)))
    check(!multi.permits(locks))
    check(!multi.copy(remember=true).permits(locks))
    val last = multi.copy(selectedBefore=true,remember=true)
    check(last.permits(locks))
    check(!last.copy(activeId=2).permits(locks))
    check(!last.copy(activeId=3).permits(mapOf(3 to false)))
    for (profile in listOf(solo,last)) {
        check(!profile.permits(null))
        check(!profile.permits(emptyMap()))
        check(!profile.permits(mapOf(1 to true)))
        check(!profile.permits(mapOf(2 to false)))
    }
    // Nuvio accounts with an implicit default have no rows in either RPC.
    val empty = emptyMap<Int, Boolean>()
    check(solo.permitsDefault(empty, empty, false))
    check(!solo.permitsDefault(empty, empty, true))
    check(!solo.permitsDefault(null, empty, false))
    check(!solo.permitsDefault(empty, null, false))
    check(!solo.permitsDefault(mapOf(1 to true), empty, false))
    check(!solo.permitsDefault(empty, mapOf(1 to true), false))
    check(!solo.permitsDefault(empty, locks, false))
    check(!multi.permitsDefault(empty, empty, false))
    check(!last.permitsDefault(empty, empty, false))
    check(!solo.copy(skipSingle=false).permitsDefault(empty, empty, false))
    check(!solo.copy(activeId=2, ids=listOf(2)).permitsDefault(empty, empty, false))
    check(!solo.copy(activeId=2).permitsDefault(empty, empty, false))
    println("Startup selection and implicit default checks passed")
}
