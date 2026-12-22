package com.nuvio.tv.live

/** One physical key sequence has one outcome, including remotes that never repeat. */
internal class SelectGesture(private val threshold:Long) {
    enum class Action { NONE, TAP, HOLD }
    var start:Long?=null
        private set
    private var delivered=false
    fun down(time:Long,repeat:Boolean):Boolean {
        if(repeat || start==time)return false
        start=time
        delivered=false
        return true
    }
    fun check(now:Long,flag:Boolean=false):Action {
        if(delivered || now-(start ?: return Action.NONE)<threshold && !flag)return Action.NONE
        delivered=true
        return Action.HOLD
    }
    fun release(now:Long,canceled:Boolean):Action {
        val action=if(canceled || delivered || start==null)Action.NONE else if(check(now)==Action.HOLD)Action.HOLD else Action.TAP
        cancel()
        return action
    }
    fun cancel(){ start=null;delivered=false }
}
