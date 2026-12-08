package com.example.common.datastore

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.login.AuthResponse
import com.example.model.login.UserResponse
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore(name = "user_prefs")
private val TOKEN_KEY = stringPreferencesKey("auth_token")
private val FCM_KEY = stringPreferencesKey("fcm_token")
private val NUMBER_KEY = stringPreferencesKey("num_token")

private val ACCESS_TOKEN= stringPreferencesKey("access_token")
private val REFRESH_TOKEN = stringPreferencesKey("refresh_token")
private val USER_ID = intPreferencesKey("user_id")
private val DISPLAY_NAME = stringPreferencesKey("display_name")
private val STATUS_TEXT = stringPreferencesKey("status_text")
private val PROFILE_URL = stringPreferencesKey("profile_url")

@Singleton
class DataStore @Inject constructor(
    @ApplicationContext private val context: Context
) {

    private val cacheMutex = Mutex()

    @Volatile
    private var cachedAccessToken: String? = null

    @Volatile
    private var isTokenCacheInitialized: Boolean = false

    private val _sessionExpired = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val sessionExpired: SharedFlow<Unit> = _sessionExpired.asSharedFlow()

    suspend fun saveUserToken(
        authResponse: AuthResponse
    ) {
        cacheMutex.withLock {
            context.dataStore.edit { pref ->
                pref[ACCESS_TOKEN] = authResponse.access_token
                pref[REFRESH_TOKEN] = authResponse.refresh_token
                pref[USER_ID] = authResponse.user_id
            }
            cachedAccessToken = authResponse.access_token
            isTokenCacheInitialized = true
        }
    }


    suspend fun saveUserData(
        authResponse: UserResponse
    ) {

        context.dataStore.edit { pref ->

            pref[USER_ID] = authResponse.id
            pref[DISPLAY_NAME] = authResponse.display_name

            authResponse.status_text?.let {
                pref[STATUS_TEXT] = it
            } ?: pref.remove(STATUS_TEXT)

            authResponse.avatar_key?.let {
                pref[PROFILE_URL] = it
            } ?: pref.remove(PROFILE_URL)



        }
    }

    suspend fun saveNumber(number:String){
        context.dataStore.edit { prefs ->
            prefs[NUMBER_KEY] = number
        }
    }

    suspend fun saveFcmToken(number: String){
        context.dataStore.edit { prefs ->
            prefs[FCM_KEY] = number
        }
    }

    suspend fun getFcmToken(): String? {
        return context.dataStore.data.firstOrNull()?.get(FCM_KEY)

    }




    fun getUserProfile(): Flow<UserResponse> {
        return context.dataStore.data.map { prefs ->
            UserResponse(
                display_name = prefs[DISPLAY_NAME] ?: "",
                avatar_key = prefs[PROFILE_URL],
                status_text = prefs[STATUS_TEXT],
                id = prefs[USER_ID] ?: 0,
                is_online = false,
                last_seen_at = null
            )
        }
    }

    suspend fun getAccessToken(): String? {
        if (isTokenCacheInitialized) return cachedAccessToken
        return cacheMutex.withLock {
            if (isTokenCacheInitialized) return@withLock cachedAccessToken
            context.dataStore.data.firstOrNull()?.get(ACCESS_TOKEN).also { token ->
                cachedAccessToken = token
                isTokenCacheInitialized = true
            }
        }
    }

    /**
     * Returns the cached access token without blocking when already initialized,
     * falling back to a one-time DataStore read on cold start.
     */
    fun getAccessTokenSync(): String? {
        if (isTokenCacheInitialized) return cachedAccessToken
        return runBlocking { getAccessToken() }
    }

    suspend fun getRefreshToken(): String? {
        return context.dataStore.data.firstOrNull()?.get(REFRESH_TOKEN)
    }

    suspend fun getUserId(): Int? {
        return context.dataStore.data.firstOrNull()?.get(USER_ID)
    }

     fun getNumber(): Flow<String?> {
        return context.dataStore.data.map { prefs ->
            prefs[NUMBER_KEY]
        }
    }

    fun getTokenFlow(): Flow<String?> {
        return context.dataStore.data.map { prefs ->
            prefs[ACCESS_TOKEN]
        }
    }

    suspend fun clearToken() {
        var hadSession = false
        cacheMutex.withLock {
            val prefsBefore = context.dataStore.data.firstOrNull()
            hadSession = cachedAccessToken != null ||
                prefsBefore?.get(ACCESS_TOKEN) != null ||
                prefsBefore?.get(REFRESH_TOKEN) != null
            context.dataStore.edit { prefs ->
                prefs.remove(ACCESS_TOKEN)
                prefs.remove(REFRESH_TOKEN)
                prefs.remove(TOKEN_KEY)
            }
            cachedAccessToken = null
            isTokenCacheInitialized = true
        }
        if (hadSession) {
            _sessionExpired.tryEmit(Unit)
        }
    }
}