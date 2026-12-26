// Eclipse TV Sports port, 2026-12-24. See SPORTS-HUB.md for attribution and modifications.
package com.nuvio.tv.livetv.record
internal object LiveTvNotice {
    var context:android.content.Context?=null
    fun show(text:String){
        val app=context?:return
        android.os.Handler(android.os.Looper.getMainLooper()).post{
            android.widget.Toast.makeText(app,text,android.widget.Toast.LENGTH_SHORT).show()
        }
    }
}
