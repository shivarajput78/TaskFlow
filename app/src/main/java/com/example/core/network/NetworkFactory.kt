package com.example.core.network

import android.content.Context
import com.example.core.local.LocalTaskFlowEngine
import com.example.core.security.SecureTokenStore
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.Authenticator
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit

class DynamicBaseUrlInterceptor(private val tokenStore: SecureTokenStore) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        if (tokenStore.isLocalMode()) return chain.proceed(original)
        val configuredUrl = tokenStore.serverBaseUrl.value.toHttpUrlOrNull()
            ?: return chain.proceed(original)
        val newUrl = original.url.newBuilder()
            .scheme(configuredUrl.scheme)
            .host(configuredUrl.host)
            .port(configuredUrl.port)
            .build()
        return chain.proceed(original.newBuilder().url(newUrl).build())
    }
}

class AuthInterceptor(private val tokenStore: SecureTokenStore) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val path = original.url.encodedPath
        if (path.endsWith("/auth/login") || path.endsWith("/auth/register") || path.endsWith("/auth/refresh")) {
            return chain.proceed(original)
        }
        val token = tokenStore.getAccessToken() ?: return chain.proceed(original)
        val authorized = original.newBuilder()
            .header("Authorization", "Bearer $token")
            .build()
        return chain.proceed(authorized)
    }
}

class LocalOrRemoteInterceptor(
    private val tokenStore: SecureTokenStore,
    private val localEngine: LocalTaskFlowEngine,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val currentUrl = tokenStore.serverBaseUrl.value
        if (currentUrl.startsWith("local://")) {
            return localEngine.handle(request)
        }
        return try {
            val activeChain = if (currentUrl == SecureTokenStore.DEFAULT_SERVER_URL) {
                chain.withConnectTimeout(1200, TimeUnit.MILLISECONDS)
            } else {
                chain
            }
            activeChain.proceed(request)
        } catch (e: IOException) {
            if (currentUrl == SecureTokenStore.DEFAULT_SERVER_URL) {
                tokenStore.setServerBaseUrl(SecureTokenStore.LOCAL_SERVER_URL)
                localEngine.handle(request)
            } else {
                throw e
            }
        }
    }
}

class TokenRefreshAuthenticator(
    private val tokenStore: SecureTokenStore,
    private val moshi: Moshi,
    private val localEngine: LocalTaskFlowEngine? = null,
) : Authenticator {
    private val lock = Any()

    override fun authenticate(route: Route?, response: Response): Request? {
        if (responseCount(response) >= 2) return null
        val path = response.request.url.encodedPath
        if (path.endsWith("/auth/refresh") || path.endsWith("/auth/login")) return null

        synchronized(lock) {
            val currentAccess = tokenStore.getAccessToken()
            val requestAccess = response.request.header("Authorization")?.removePrefix("Bearer ")?.trim()
            if (currentAccess != null && currentAccess != requestAccess) {
                return response.request.newBuilder()
                    .header("Authorization", "Bearer $currentAccess")
                    .build()
            }

            val refreshToken = tokenStore.getRefreshToken() ?: run {
                tokenStore.clearSession()
                return null
            }

            val baseUrl = if (tokenStore.isLocalMode()) {
                SecureTokenStore.DEFAULT_SERVER_URL.trimEnd('/')
            } else {
                tokenStore.serverBaseUrl.value.trimEnd('/')
            }
            val refreshJson = """{"refreshToken":"$refreshToken"}"""
            val refreshReq = Request.Builder()
                .url("$baseUrl/api/v1/auth/refresh")
                .post(refreshJson.toRequestBody("application/json".toMediaType()))
                .build()

            return runCatching {
                val res = if (tokenStore.isLocalMode() && localEngine != null) {
                    localEngine.handle(refreshReq)
                } else {
                    val refreshClient = OkHttpClient.Builder()
                        .connectTimeout(10, TimeUnit.SECONDS)
                        .readTimeout(10, TimeUnit.SECONDS)
                        .build()
                    refreshClient.newCall(refreshReq).execute()
                }
                res.use { r ->
                    if (!r.isSuccessful) {
                        tokenStore.clearSession()
                        return null
                    }
                    val bodyStr = r.body?.string() ?: return null
                    val adapter = moshi.adapter(AuthEnvelope::class.java)
                    val parsed = adapter.fromJson(bodyStr)?.data ?: return null
                    tokenStore.saveSession(
                        accessToken = parsed.accessToken,
                        refreshToken = parsed.refreshToken,
                        userId = parsed.user.id,
                        userEmail = parsed.user.email,
                        userFullName = parsed.user.fullName,
                    )
                    response.request.newBuilder()
                        .header("Authorization", "Bearer ${parsed.accessToken}")
                        .build()
                }
            }.getOrElse {
                null
            }
        }
    }

    private fun responseCount(response: Response): Int {
        var res: Response? = response
        var count = 1
        while (res?.priorResponse != null) {
            count++
            res = res.priorResponse
        }
        return count
    }

    private data class AuthEnvelope(val success: Boolean, val data: AuthPayloadDto?)
}

object NetworkFactory {
    fun createMoshi(): Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    fun createOkHttpClient(
        tokenStore: SecureTokenStore,
        moshi: Moshi,
        localEngine: LocalTaskFlowEngine? = null,
    ): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
            redactHeader("Authorization")
        }
        val builder = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .addInterceptor(DynamicBaseUrlInterceptor(tokenStore))
            .addInterceptor(AuthInterceptor(tokenStore))
            .addInterceptor(logging)
            .authenticator(TokenRefreshAuthenticator(tokenStore, moshi, localEngine))

        if (localEngine != null) {
            builder.addInterceptor(LocalOrRemoteInterceptor(tokenStore, localEngine))
        }
        return builder.build()
    }

    fun createApi(
        context: Context,
        tokenStore: SecureTokenStore,
        socketManager: SocketManager? = null,
    ): TaskFlowApi {
        val moshi = createMoshi()
        val localEngine = LocalTaskFlowEngine(context, socketManager)
        val client = createOkHttpClient(tokenStore, moshi, localEngine)
        return Retrofit.Builder()
            .baseUrl(SecureTokenStore.DEFAULT_SERVER_URL)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(TaskFlowApi::class.java)
    }
}
