package com.nuvio.tv.data.simkl

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SimklAuthRepository(
    private val apiClient: SimklApiClient,
    private val configuration: SimklApiConfiguration,
    private val storage: SimklAuthStorage,
    private val nowEpochMs: () -> Long = System::currentTimeMillis
) {
    @Inject
    constructor(
        apiClient: SimklApiClient,
        configuration: SimklApiConfiguration,
        storage: SimklAuthStorage
    ) : this(apiClient, configuration, storage, System::currentTimeMillis)

    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    val state: StateFlow<SimklAuthState> = storage.state

    fun hasRequiredCredentials(): Boolean = configuration.clientId.isNotBlank()

    private class Pending(val scope: SimklAuthScope, val code: String, var nextAt: Long)
    @Volatile private var pending: Pending? = null

    suspend fun startPinAuth(): SimklPinSession = mutex.withLock {
        val scope = storage.currentScope()
        if (!hasRequiredCredentials()) throw SimklAuthException(SimklAuthError.MISSING_CLIENT_ID)
        check(!state.value.isAuthenticated)
        val payload = exchange("device", mapOf("scope" to "media:read media:write"))
        val code = payload.userCode
        val device = payload.deviceCode
        val interval = payload.interval ?: 5
        val seconds = payload.expiresIn
        if (code == null || !Regex("[a-zA-Z0-9]{4}-[a-zA-Z0-9]{4}").matches(code) ||
            device.isNullOrBlank() || seconds == null || seconds !in 1L..86400L ||
            interval !in 1..3600 || payload.verificationUri?.trimEnd('/') != "https://simkl.com/pin")
            throw SimklAuthException(SimklAuthError.INVALID_PIN_RESPONSE)
        val session = SimklPinSession(code, "https://simkl.com/pin", nowEpochMs() + seconds * 1000, interval)
        pending = Pending(scope, device, nowEpochMs() + interval * 1000L)
        if (!storage.savePinSession(session, scope)) {
            pending = null
            throw SimklAuthException(SimklAuthError.PIN_INVALIDATED)
        }
        session
    }

    suspend fun pollPin(): SimklPinPollResult = mutex.withLock {
        val scope = storage.currentScope()
        val session = state.value.pinSession ?: return@withLock SimklPinPollResult.Invalidated
        fun finish(expired: Boolean): SimklPinPollResult {
            pending = null
            storage.clearPinSession(if (expired) SimklAuthError.PIN_EXPIRED else SimklAuthError.PIN_INVALIDATED, scope)
            return if (expired) SimklPinPollResult.Expired else SimklPinPollResult.Invalidated
        }
        if (nowEpochMs() >= session.expiresAtEpochMs) return@withLock finish(true)
        val grant = pending?.takeIf { it.scope == scope } ?: return@withLock finish(false)
        if (nowEpochMs() < grant.nextAt) return@withLock SimklPinPollResult.Pending
        grant.nextAt = nowEpochMs() + session.intervalSeconds * 1000L
        val payload = exchange("token", mapOf("device_code" to grant.code,
            "grant_type" to "urn:ietf:params:oauth:grant-type:device_code"))
        if (pending !== grant || !storage.isCurrent(scope) || state.value.pinSession != session)
            return@withLock SimklPinPollResult.Invalidated
        when (payload.error) {
            "authorization_pending" -> return@withLock SimklPinPollResult.Pending
            "slow_down" -> {
                val interval = (session.intervalSeconds + 5).coerceAtMost(3600)
                grant.nextAt = nowEpochMs() + interval * 1000L
                storage.savePinSession(session.copy(intervalSeconds = interval), scope)
                return@withLock SimklPinPollResult.Pending
            }
            "expired_token" -> return@withLock finish(true)
            null -> Unit
            else -> return@withLock finish(false)
        }
        val token = payload.accessToken
        val refresh = payload.refreshToken
        val seconds = payload.expiresIn
        if (token.isNullOrBlank() || refresh.isNullOrBlank() || seconds == null || seconds !in 1L..31536000L)
            return@withLock finish(false)
        pending = null
        if (!storage.saveGrant(SimklAuthorization(scope, token, refresh, nowEpochMs() + seconds * 1000L)))
            return@withLock SimklPinPollResult.Invalidated
        try {
            refreshUserSettings(scope = scope)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Identity lookup can be retried independently of authentication.
        }
        SimklPinPollResult.Authorized
    }

    suspend fun refreshUserSettings(
        activityWatermark: String? = null,
        scope: SimklAuthScope = storage.currentScope()
    ): String? {
        if (!storage.isCurrent(scope) || !storage.state.value.isAuthenticated) return null
        val response = apiClient.execute(
            request = SimklApiRequest(SimklHttpMethod.POST, "/users/settings"),
            expectedAuthScope = scope
        )
        val settings = runCatching { json.decodeFromString<SimklUserSettingsResponse>(response.body) }.getOrNull()
            ?: return null
        val username = settings.user?.name?.trim()?.takeIf(String::isNotBlank)
        val saved = storage.saveIdentity(
            username = username,
            accountId = settings.account?.id,
            settingsActivityWatermark = activityWatermark,
            scope = scope
        )
        return username.takeIf { saved }
    }

    suspend fun synchronizeUserSettings(activityWatermark: String?) {
        val authScope = storage.currentScope()
        if (!storage.state.value.isAuthenticated) return
        try {
            when (simklSettingsRefreshAction(storage.state.value, activityWatermark)) {
                SimklSettingsRefreshAction.NONE -> Unit
                SimklSettingsRefreshAction.RECORD_WATERMARK -> {
                    storage.recordSettingsActivityWatermark(requireNotNull(activityWatermark), authScope)
                }
                SimklSettingsRefreshAction.FETCH -> refreshUserSettings(activityWatermark, authScope)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            Unit
        }
    }

    fun cancelPinAuth() {
        pending = null
        storage.clearPinSession()
    }

    suspend fun disconnect() {
        pending = null
        val old = storage.authorization()
        storage.clearAuth(scope = old?.scope ?: storage.currentScope(), expectedAccessToken = old?.accessToken)
        if (old != null) try {
            apiClient.oauth("revoke", mapOf("token" to (old.refreshToken ?: old.accessToken)))
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // Local credentials have already been removed.
        }
    }

    private suspend fun exchange(path: String, fields: Map<String, String>): SimklPinResponse {
        val response = try {
            apiClient.oauth(path, fields)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            throw SimklAuthException(SimklAuthError.NETWORK, error)
        }
        if (path == "token" && response.status == 429) return SimklPinResponse(error = "slow_down")
        if (response.status >= 500) throw SimklAuthException(SimklAuthError.NETWORK)
        val value = runCatching { json.decodeFromString<SimklPinResponse>(response.body) }
            .getOrElse { throw SimklAuthException(SimklAuthError.INVALID_PIN_RESPONSE, it) }
        if (response.status !in 200..299 && value.error == null)
            throw SimklAuthException(SimklAuthError.INVALID_PIN_RESPONSE)
        return value
    }
}
