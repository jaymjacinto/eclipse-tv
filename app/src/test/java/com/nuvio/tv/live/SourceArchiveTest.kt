package com.nuvio.tv.live

import com.nuvio.tv.EclipseCloud
import com.nuvio.tv.EclipseStyle
import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.remote.supabase.SupabaseProfileSettingsBlob
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.result.PostgrestResult
import io.github.jan.supabase.serializer.KotlinXSerializer
import io.ktor.http.Headers
import io.mockk.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class SourceArchiveTest {
    @Test fun profileThreeCanPreserveOneExactAccountCopyOnly()=runTest {
        val auth=mockk<AuthManager>()
        val profiles=mockk<ProfileManager>()
        val api=mockk<Postgrest>()
        val style=mockk<EclipseStyle>()
        every {auth.currentUserId} returns "owner"
        every {style.account} returns "owner"
        every {style.id} returns 3
        every {profiles.activeProfileReady} returns MutableStateFlow(true)
        every {profiles.activeProfileId} returns MutableStateFlow(3)
        coEvery {auth.getEffectiveUserId(false)} returns "owner"
        coEvery {auth.refreshSessionIfJwtExpired(any())} returns false
        every {api.serializer} returns KotlinXSerializer(Json)
        val original=AccountSources.seal("owner",AccountSources.generate(),emptyList())
        val active="eclipse_tv_sources_1"
        val archive="eclipse_tv_hold_1"
        val records=mutableMapOf(active to SupabaseProfileSettingsBlob(1,original,"original"))
        var dropped=true
        var writes=0
        coEvery {api.rpc(any(),any<JsonObject>(),any())} coAnswers {
            val args=secondArg<JsonObject>()
            assertEquals(1,args.getValue("p_profile_id").jsonPrimitive.int)
            val platform=args.getValue("p_platform").jsonPrimitive.content
            val row=records[platform]
            val data=when(firstArg<String>()) {
                "sync_pull_profile_settings_blob" -> Json.encodeToString(listOfNotNull(row))
                "sync_push_profile_settings_blob_guarded" -> {
                    assertEquals(archive,platform)
                    assertNull(row)
                    assertEquals(JsonNull,args["p_expected_updated_at"])
                    writes++
                    if(!dropped)records[platform]=SupabaseProfileSettingsBlob(1,args.getValue("p_settings_json").jsonObject,"saved")
                    "[]"
                }
                else -> error("Unexpected RPC")
            }
            PostgrestResult(data,Headers.Empty,api)
        }
        val service=EclipseCloud(auth,profiles,api)
        val doc=service.sourceCopy(style)!!.settingsJson
        assertEquals(original,doc)
        assertTrue(runCatching {service.archiveSources(style,doc)}.isFailure)
        assertNull(records[archive])
        dropped=false
        service.archiveSources(style,doc)
        assertEquals(original,records.getValue(archive).settingsJson)
        service.archiveSources(style,doc)
        assertTrue(runCatching {service.archiveSources(style,JsonObject(emptyMap()))}.isFailure)
        assertEquals(2,writes)
        assertEquals(original,records.getValue(active).settingsJson)
        assertEquals(original,records.getValue(archive).settingsJson)
    }
}
