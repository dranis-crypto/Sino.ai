package com.sinaai.app.security

object EndpointPolicy {
    fun isSecure(url: String) = url.startsWith("https://")
}
