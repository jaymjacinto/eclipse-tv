package com.nuvio.tv.ui.screens.home
fun main() {
    for (count in 1..5) {
        for (i in 0 until count) {
            check(quickStep(quickStep(i,1,count),-1,count) == i)
            check(quickStep(i,0,count) == i)
        }
        check(quickStep(0,-1,count) == count-1)
        check(quickStep(count-1,1,count) == 0)
    }
    check(runCatching { quickStep(0,1,0) }.isFailure)
    println("Quick settings navigation arithmetic passed")
}
