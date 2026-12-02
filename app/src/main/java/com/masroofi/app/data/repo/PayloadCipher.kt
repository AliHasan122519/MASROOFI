package com.masroofi.app.data.repo

/** Encrypts sensitive text at rest (raw notification bodies). Implemented with Android Keystore AES-GCM in production. */
interface PayloadCipher {
    fun encrypt(plain: String): String
    fun decrypt(cipher: String): String
}

object NoopCipher : PayloadCipher {
    override fun encrypt(plain: String) = plain
    override fun decrypt(cipher: String) = cipher
}
