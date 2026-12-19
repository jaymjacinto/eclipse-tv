package com.nuvio.tv.ui.screens.home

fun main() {
    check(!cinemaReady(cinemaDelay(0), 600000, true))
    for (n in 1..3) {
        val delay = cinemaDelay(n)
        check(delay == n * 10000L)
        check(!cinemaReady(delay, delay - 1, true))
        check(cinemaReady(delay, delay, true))
        check(!cinemaReady(delay, delay + 1, false))
    }
    check((0..2).map { transitionTime(180,it) } == listOf(0,90,180))
    val ids = listOf("Y","A","C")
    check(restoreCard(ids, "C") == 2)
    check(restoreCard(ids.sorted(), "C") == 1)
    check(restoreCard(ids, "unknown") == 0)
    check(restoreCard(emptyList(), null) == 0)
    println("18 Cinema Mode, motion and folder restoration checks passed")
}
