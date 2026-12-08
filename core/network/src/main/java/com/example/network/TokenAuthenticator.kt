package com.example.network

import android.util.Log
import com.example.common.datastore.DataStore
import com.example.model.login.RefreshTokenRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TokenAuthenticator @Inject constructor(
    private val dataStore: DataStore,
    private val refreshAuthService: RefreshAuthService,
) : Authenticator {

    private val refreshMutex = Mutex()

    companion object {
        private const val TAG = "TokenAuthenticator"
    }

    override fun authenticate(route: Route?, response: Response): Request? {
        if (response.code != 401) return null

        if (responseCount(response) >= 3) {
            Log.e(TAG, "Failed to authenticate after multiple retries for URL: ${response.request.url}")
            return null
        }

        val failedToken = response.request.header("Authorization")?.removePrefix("Bearer ")

        return runBlocking {
            refreshMutex.withLock {
                val currentToken = dataStore.getAccessToken()

                // If another request already refreshed the token while we waited, retry with it
                if (!currentToken.isNullOrEmpty() && currentToken != failedToken) {
                    Log.d(TAG, "Token already refreshed. Retrying request with updated token.")
                    return@withLock response.request.newBuilder()
                        .header("Authorization", "Bearer $currentToken")
                        .build()
                }

                val refreshToken = dataStore.getRefreshToken()
                if (refreshToken.isNullOrEmpty()) {
                    Log.w(TAG, "401 for ${response.request.url}, but refresh token is missing. Clearing tokens.")
                    dataStore.clearToken()
                    return@withLock null
                }

                Log.d(TAG, "401 for ${response.request.url}. Refreshing token...")

                try {
                    val refreshResponse = refreshAuthService.refreshToken(
                        RefreshTokenRequest(refreshToken)
                    )
                    val newAuthData = refreshResponse.body()?.data

                    when {
                        refreshResponse.isSuccessful && newAuthData != null -> {
                            Log.d(TAG, "Token refresh succeeded. Saving updated tokens.")
                            dataStore.saveUserToken(newAuthData)
                            response.request.newBuilder()
                                .header("Authorization", "Bearer ${newAuthData.access_token}")
                                .build()
                        }

                        refreshResponse.code() == 401 || refreshResponse.code() == 403 -> {
                            Log.e(TAG, "Refresh token rejected (${refreshResponse.code()}). Clearing tokens.")
                            dataStore.clearToken()
                            null
                        }

                        else -> {
                            Log.e(TAG, "Refresh failed with HTTP ${refreshResponse.code()} or empty body; keeping stored session.")
                            null
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    Log.e(TAG, "Network error during token refresh; keeping stored session.", e)
                    null
                } catch (e: Exception) {
                    Log.e(TAG, "Unexpected error during token refresh; keeping stored session.", e)
                    null
                }
            }
        }
    }

    private fun responseCount(response: Response): Int {
        var result = 1
        var prior = response.priorResponse
        while (prior != null) {
            result++
            prior = prior.priorResponse
        }
        return result
    }
}
