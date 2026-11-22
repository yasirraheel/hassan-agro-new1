package com.example.data.remote

import android.content.Context
import com.example.util.AppSecurityVault
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

interface CustomServerApi {
    @GET("api/v1/health")
    suspend fun health(): HealthResponse

    @POST("api/v1/auth/login")
    suspend fun login(@Body request: LoginRequest): retrofit2.Response<AuthResponse>

    @POST("api/v1/auth/register")
    suspend fun register(@Body request: RegisterRequest): retrofit2.Response<AuthResponse>

    @GET("api/v1/auth/me")
    suspend fun me(): retrofit2.Response<MeResponse>

    @POST("api/v1/auth/logout")
    suspend fun logout(): LogoutResponse

    // Business Owner In-App Team & Custom Roles Management
    @GET("api/v1/team")
    suspend fun getTeamOverview(@Query("businessId") businessId: String): retrofit2.Response<TeamOverviewResponse>

    @POST("api/v1/team/roles")
    suspend fun createTeamRole(@Body request: SaveTeamRoleRequest): retrofit2.Response<TeamActionResponse>

    @PUT("api/v1/team/roles/{id}")
    suspend fun updateTeamRole(@Path("id") id: String, @Body request: SaveTeamRoleRequest): retrofit2.Response<TeamActionResponse>

    @DELETE("api/v1/team/roles/{id}")
    suspend fun deleteTeamRole(@Path("id") id: String, @Query("businessId") businessId: String): retrofit2.Response<TeamActionResponse>

    @POST("api/v1/team/users")
    suspend fun createTeamUser(@Body request: SaveTeamUserRequest): retrofit2.Response<TeamActionResponse>

    @PUT("api/v1/team/users/{id}")
    suspend fun updateTeamUser(@Path("id") id: String, @Body request: SaveTeamUserRequest): retrofit2.Response<TeamActionResponse>

    @POST("api/v1/team/users/{id}/toggle")
    suspend fun toggleTeamUser(@Path("id") id: String, @Body request: ToggleTeamUserRequest): retrofit2.Response<TeamActionResponse>

    @DELETE("api/v1/team/users/{id}")
    suspend fun deleteTeamUser(@Path("id") id: String, @Query("businessId") businessId: String): retrofit2.Response<TeamActionResponse>

    @POST("api/v1/sync/push")
    suspend fun pushSync(@Body request: SyncPushRequest): SyncPushResponse

    @GET("api/v1/sync/pull")
    suspend fun pullSync(@Query("since") since: Long): SyncPullResponse

    @POST("api/v1/sync/businesses/{id}/reset")
    suspend fun resetBusiness(
        @Path("id") id: String,
        @Body request: BusinessResetRequest
    ): retrofit2.Response<BusinessResetResponse>
}

object CustomServerClientFactory {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    fun buildOkHttpClient(context: Context, apiToken: String, deviceId: String): OkHttpClient {
        val appContext = context.applicationContext
        val sealedConfig = AppSecurityVault.resolveConfig(appContext)
        val packageName = appContext.packageName
        val certSha256 = AppSecurityVault.getSigningCertSha256(appContext)

        val authAndAttestationInterceptor = Interceptor { chain ->
            val original = chain.request()
            val timestampSeconds = (System.currentTimeMillis() / 1000L).toString()
            val signature = AppSecurityVault.computeRequestSignature(
                packageName = packageName,
                certSha256 = certSha256,
                timestampSeconds = timestampSeconds,
                method = original.method,
                encodedPath = original.url.encodedPath,
                appSecret = sealedConfig.appSecret
            )

            val builder = original.newBuilder()
                .header("Accept", "application/json")
                .header("X-Device-Id", deviceId)
                .header("X-App-Package", packageName)
                .header("X-App-Timestamp", timestampSeconds)

            if (certSha256.isNotBlank()) {
                builder.header("X-App-Cert", certSha256)
            }
            if (signature.isNotBlank()) {
                builder.header("X-App-Signature", signature)
            }
            if (apiToken.isNotBlank()) {
                builder.header("Authorization", "Bearer $apiToken")
            }
            chain.proceed(builder.build())
        }

        return OkHttpClient.Builder()
            .addInterceptor(authAndAttestationInterceptor)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    fun createApi(context: Context, apiToken: String, deviceId: String): CustomServerApi {
        val baseUrl = AppSecurityVault.getBaseUrl(context)
        if (!baseUrl.startsWith("http://") && !baseUrl.startsWith("https://")) {
            throw IllegalStateException("Cloud service configuration is unavailable in this build.")
        }
        val client = buildOkHttpClient(context, apiToken, deviceId)
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(CustomServerApi::class.java)
    }

    fun openRealtimeSyncSocket(
        context: Context,
        apiToken: String,
        deviceId: String,
        onSyncSignal: () -> Unit,
        onStatusChanged: (Boolean) -> Unit
    ): WebSocket? {
        val trimmed = AppSecurityVault.getWsUrl(context).trim()
        if (!trimmed.startsWith("ws://") && !trimmed.startsWith("wss://")) return null
        val client = buildOkHttpClient(context, apiToken, deviceId)
        val request = Request.Builder().url(trimmed).build()
        return client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                onStatusChanged(true)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                onSyncSignal()
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                onStatusChanged(false)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                onStatusChanged(false)
            }
        })
    }
}
