package com.universalremote.core.security

/**
 * Encrypts and decrypts sensitive device pairing credentials (tokens, PSKs, certificates)
 * before storing them in the local Room database.
 */
interface CredentialCipher {
    fun encrypt(plaintext: String): String
    fun decrypt(ciphertext: String): String
}
