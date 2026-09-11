package com.tiebalite.watch.network

import java.security.MessageDigest

object SignUtils {
    const val APP_SALT = "tiebaclient!!!"

    fun sign(params: Map<String, Any?>, salt: String = APP_SALT): String {
        val source = buildString {
            params.toSortedMap().forEach { (key, value) -> append(key).append('=').append(value ?: "") }
            append(salt)
        }
        return md5(source)
    }

    fun md5(value: String): String = MessageDigest.getInstance("MD5")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}
