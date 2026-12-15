package com.musicgnom.app

internal object EmailCode {
    fun request(email: String) = json("email" to email.trim(), "create_user" to true)
    fun valid(token: String) = token.length in 6..8 && token.all { it in '0'..'9' }
    fun verify(email: String, token: String) = json(
        "email" to email.trim(), "token" to token, "type" to "email"
    )
}
