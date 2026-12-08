package com.example.network

import com.example.model.ApiResponse
import com.example.model.login.AuthResponse
import com.example.model.login.RefreshTokenRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

interface RefreshAuthService {

    @POST("/users/refresh-token")
    suspend fun refreshToken(
        @Body request: RefreshTokenRequest
    ): Response<ApiResponse<AuthResponse>>
}
