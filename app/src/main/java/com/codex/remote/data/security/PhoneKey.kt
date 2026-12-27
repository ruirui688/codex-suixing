package com.codex.remote.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import net.schmizz.sshj.common.Buffer
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.spec.ECGenParameterSpec
import java.util.Base64

// One identity for this installation. Only the public part is shared with computers.
internal object PhoneKey {
    private const val alias = "suixing_ssh_p256_v1"

    @Synchronized
    fun getOrCreate(): KeyPair {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        store.getCertificate(alias)?.let {
            return KeyPair(it.publicKey, store.getKey(alias, null) as PrivateKey)
        }
        return KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").run {
            initialize(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build())
            generateKeyPair()
        }
    }

    fun publicLine(): String {
        val blob = Buffer.PlainBuffer().putPublicKey(getOrCreate().public).compactData
        return "ecdsa-sha2-nistp256 " + Base64.getEncoder().encodeToString(blob) + " codex-phone"
    }
}
