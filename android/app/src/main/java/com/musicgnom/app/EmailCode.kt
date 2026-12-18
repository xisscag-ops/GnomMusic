package com.musicgnom.app

internal object EmailCode {
    fun providerError(errorCode: String, message: String): String? = when {
        errorCode == "email_provider_disabled" || "email logins are disabled" in message ||
            "email provider is disabled" in message -> "Вход по почте отключён на сервере GnomMusic."
        errorCode == "signup_disabled" || "signups not allowed" in message ->
            "Регистрация новых аккаунтов временно отключена."
        errorCode == "email_address_not_authorized" || "email address not authorized" in message ->
            "Почтовый сервис пока отправляет коды только участникам проекта."
        else -> null
    }

    fun request(email: String) = json("email" to email.trim(), "create_user" to true)
    fun valid(token: String) = token.length in 6..8 && token.all { it in '0'..'9' }
    fun verify(email: String, token: String) = json(
        "email" to email.trim(), "token" to token, "type" to "email"
    )
}
