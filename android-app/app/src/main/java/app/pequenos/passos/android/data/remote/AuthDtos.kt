package app.pequenos.passos.android.data.remote

import kotlinx.serialization.Serializable

@Serializable
internal data class RegisterBody(
    val email: String,
    val password: String,
    val displayName: String? = null,
    val timezone: String? = null,
    val acceptedTermsVersion: String,
    val clientType: String = CLIENT_TYPE,
)

@Serializable
internal data class LoginBody(val email: String, val password: String, val clientType: String = CLIENT_TYPE)

@Serializable
internal data class RefreshBody(val refreshToken: String)

@Serializable
internal data class EmailBody(val email: String)

@Serializable
internal data class CodeBody(val email: String, val code: String)

@Serializable
internal data class PasswordResetBody(val email: String, val code: String, val newPassword: String)

@Serializable
internal data class SessionResponse(val accessToken: String, val accessTokenExpiresAt: String? = null, val refreshToken: String? = null)

internal const val CLIENT_TYPE = "ANDROID"
