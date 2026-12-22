package com.nuvio.tv.livetv.ui

// Size the actual video view. SurfaceView does not reliably follow a transformed Compose layer.
internal fun pictureFrame(width:Float,height:Float,source:Float,mode:Int):Pair<Float,Float> {
    if(source<=0f || !source.isFinite() || mode==2 || height<=0f) return width to height
    val ratio=source.coerceIn(.25f,4f)
    val fitWidth=minOf(width,height*ratio)
    val scale=if(mode==1) maxOf(1.14f,width/fitWidth,height*ratio/fitWidth) else 1f
    return (fitWidth*scale) to (fitWidth*scale/ratio)
}
