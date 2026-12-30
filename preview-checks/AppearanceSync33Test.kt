package com.nuvio.tv

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.profile.ProfileManager
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.postgrest
import io.mockk.*
import java.time.Instant
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.*
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Two devices with their own storage run the real appearance sync against a small stand-in server. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AppearanceSync33Test {
    private val main = "eclipse_tv_2"
    private val rows = mutableMapOf<String, Pair<JsonObject, String>>()
    private var clock = Instant.parse("2026-12-30T04:00:00Z")
    private val server = MockWebServer()
    private lateinit var cloud: EclipseCloud

    @Before fun open() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = synchronized(rows) {
                val args = Json.parseToJsonElement(request.body!!.utf8()).jsonObject
                val platform = args.getValue("p_platform").jsonPrimitive.content
                val row = rows[platform]
                fun reply(code: Int, body: String) = MockResponse.Builder().code(code)
                    .addHeader("Content-Type", "application/json").body(body).build()
                if (request.url.encodedPath.endsWith("_guarded")) {
                    if (args["p_expected_updated_at"]!!.jsonPrimitive.contentOrNull != row?.second)
                        return@synchronized reply(409, """{"message":"changed"}""")
                    clock = clock.plusSeconds(1)
                    rows[platform] = args.getValue("p_settings_json").jsonObject to clock.toString().replace("Z", ".123456+00:00")
                    reply(200, "null")
                } else reply(200, buildJsonArray {
                    row?.let { add(buildJsonObject { put("profile_id", 1); put("settings_json", it.first); put("updated_at", it.second) }) }
                }.toString())
            }
        }
        server.start()
        val auth = mockk<AuthManager>()
        every { auth.currentUserId } returns "viewer"
        coEvery { auth.refreshSessionIfJwtExpired(any()) } returns false
        val profile = mockk<ProfileManager>()
        every { profile.activeProfileReady } returns MutableStateFlow(true)
        every { profile.activeProfileId } returns MutableStateFlow(1)
        val client = createSupabaseClient(server.url("/").toString(), "test") { install(Postgrest) }
        cloud = EclipseCloud(auth, profile, client.postgrest)
    }
    @After fun close() { server.close(); Dispatchers.resetMain() }

    private fun device(name: String): EclipseStyle {
        val own = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun getSharedPreferences(key: String, mode: Int) = super.getSharedPreferences("$name-$key", mode)
        }
        return EclipseStyle(own as Context, "viewer", 1).also { it.prefs.registerOnSharedPreferenceChangeListener(it.listener) }
    }
    private fun EclipseStyle.pick(key: String, value: Int, at: Instant = clock) =
        prefs.edit().putInt(key, value).putLong("_edited", at.toEpochMilli()).apply()
    private fun sync(vararg devices: EclipseStyle) = runBlocking {
        for (d in devices) { cloud.sync(d); assertTrue(d.message, d.verified) }
    }
    private fun same(a: EclipseStyle, b: EclipseStyle) = assertEquals(a.snapshot(), b.snapshot())

    @Test fun oneSettingChangedOnBothDevicesNoLongerStopsTheRest() {
        val a = device("a"); val b = device("b")
        a.pick("accent", 5); sync(a, b); same(a, b)

        a.pick("accent", 2); a.pick("art_style", 3); sync(a)
        b.pick("accent", 4, clock.plusSeconds(60)); b.pick("nav_style", 2, clock.plusSeconds(60))
        sync(b, a); same(a, b)
        assertEquals("The later choice wins", "4", a.snapshot()["accent"])
        assertEquals("3", b.snapshot()["art_style"])
        assertEquals("2", a.snapshot()["nav_style"])

        // The other way round: this device changed it first, so the newer cloud copy stays.
        b.pick("accent", 1, clock.minusSeconds(60)); a.pick("accent", 3); sync(a, b); same(a, b)
        assertEquals("3", b.snapshot()["accent"])
    }

    @Test fun everyAppearanceSettingReachesTheOtherDevice() {
        val a = device("a"); val b = device("b")
        sync(a, b)
        StyleRules.limits.forEach { (key, top) -> a.pick(key, top) }
        a.prefs.edit().putBoolean("ambient", true).putBoolean("introMotion", false).putBoolean("introChime", true).putBoolean("cinema", true)
            .putString("layout", "CUSTOM").putString("@films", "Large").putInt("shape_" + styleId("row"), 1)
            .putString("home_" + styleId("row"), "Compact").putString("format_" + styleId("set"), "POSTER").apply()
        sync(a, b); same(a, b)
        assertEquals(StyleRules.limits.size + 9, b.snapshot().size)
        // Back to a value and a setting removed again.
        a.prefs.edit().remove("@films").putInt("accent", 0).apply(); sync(a, b); same(a, b)
    }

    @Test fun settingsFromANewerVersionAreKeptAndSkipped() {
        val a = device("a"); val b = device("b")
        a.pick("accent", 5); a.pick("nav_style", 1); sync(a, b)
        val (doc, time) = rows.getValue(main)
        val groups = doc.getValue("groups").jsonObject
        rows[main] = JsonObject(doc + ("groups" to JsonObject(groups + mapOf(
            "COLORS" to JsonObject(groups.getValue("COLORS").jsonObject + mapOf("accent" to JsonPrimitive("9"), "glow" to JsonPrimitive("1"))),
            "FUTURE" to buildJsonObject { put("x", "1") })))) to time
        a.pick("nav_style", 3); sync(a, b)
        assertEquals("3", b.snapshot()["nav_style"])
        assertEquals("Own value stays", "5", b.snapshot()["accent"])
        val after = rows.getValue(main).first.getValue("groups").jsonObject
        assertEquals("9", after.getValue("COLORS").jsonObject.getValue("accent").jsonPrimitive.content)
        assertEquals("1", after.getValue("COLORS").jsonObject.getValue("glow").jsonPrimitive.content)
        assertTrue("FUTURE" in after)
    }

    @Test fun aDeviceStuckByTheOldVersionRecoversByItself() {
        val a = device("a"); val b = device("b")
        a.pick("accent", 5); sync(a, b)
        a.pick("accent", 2); sync(a)
        b.prefs.edit().putInt("accent", 4).remove("_edited").putString("_baseline", "{broken").apply()
        sync(b); same(a, b)
        assertEquals("2", b.snapshot()["accent"])
        rows.remove(main); sync(b, a); same(a, b)
        assertTrue("A missing cloud copy is made again", main in rows)
    }
}
