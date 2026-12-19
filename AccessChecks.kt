package com.nuvio.tv.core.tmdb
import okhttp3.Request
fun main(){
    val f = EclipseAccess.javaClass.getDeclaredMethod("attach", Request::class.java, String::class.java).apply { isAccessible=true }
    fun request(value:String,base:String="https://api.themoviedb.org") = f.invoke(EclipseAccess, Request.Builder().url("$base/3/configuration?api_key=&language=en").build(),value) as Request
    val dummy = "a".repeat(32)
    check(request(dummy).url.queryParameterValues("api_key")==listOf(dummy))
    check(request(dummy).url.queryParameter("language")=="en")
    check(request("abc.def.ghi").url.queryParameter("api_key")==null)
    check(request("abc.def.ghi").header("Authorization")=="Bearer abc.def.ghi")
    for(host in listOf("http://api.themoviedb.org","https://api.themoviedb.org.example.com","https://api.themoviedb.org:444"))
        check(runCatching{ request(dummy,host) }.isFailure)
    check(EclipseAccess.check("bad")!=null)
    println("8 offline checks passed")
}
