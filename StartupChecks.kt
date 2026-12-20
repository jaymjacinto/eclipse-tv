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
    println("16 startup checks passed")
}
