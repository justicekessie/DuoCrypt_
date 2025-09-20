// app/src/main/java/com/duomessenger/crypto/Crypto.kt
package com.duomessenger.crypto

import com.google.crypto.tink.CleartextKeysetHandle
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.hybrid.HybridConfig
import com.google.crypto.tink.hybrid.HybridDecryptFactory
import com.google.crypto.tink.hybrid.HybridEncryptFactory
import com.google.crypto.tink.hybrid.HpkeParameters
import com.google.crypto.tink.hybrid.HpkePublicKey
import com.google.crypto.tink.hybrid.HpkePrivateKey
import com.google.crypto.tink.hybrid.HpkeParameters.KemId
import com.google.crypto.tink.hybrid.HpkeParameters.KdfId
import com.google.crypto.tink.hybrid.HpkeParameters.AeadId
import com.google.crypto.tink.TinkConfig
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.integration.android.AndroidKeysetManager

object Crypto {
    init { TinkConfig.register(); HybridConfig.register() }

    private const val PREF_FILE = "duo_tink"
    private const val MASTER_KEY_URI = "android-keystore://duo_master_key"
    private const val KEYSET_NAME = "duo_keyset"

    // Create or load a HPKE keyset (EC DH + AEAD)
    fun loadOrCreateKeyset(appContext: android.content.Context): KeysetHandle {
        val params = HpkeParameters.builder()
            .setKemId(KemId.DHKEM_X25519_HKDF_SHA256)
            .setKdfId(KdfId.HKDF_SHA256)
            .setAeadId(AeadId.AES_256_GCM)
            .build()
        val template = KeyTemplates.get("HPKE_BASE_MODE_X25519_HKDF_SHA256_AES_256_GCM")

        return AndroidKeysetManager.Builder()
            .withSharedPref(appContext, KEYSET_NAME, PREF_FILE)
            .withKeyTemplate(template)
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
    }

    fun publicKeyToJson(pubHandle: KeysetHandle): String {
        val publicHandle = pubHandle.publicKeysetHandle
        val json = com.google.crypto.tink.JsonKeysetWriter.withString()
        publicHandle.write(json, null)
        return json.toString()
    }

    fun publicKeyFromJson(json: String): KeysetHandle {
        val reader = com.google.crypto.tink.JsonKeysetReader.withString(json)
        return KeysetHandle.read(reader)
    }

    fun encryptToRecipient(recipientPublic: KeysetHandle, plaintext: ByteArray, contextInfo: ByteArray? = null): ByteArray {
        val primitive = HybridEncryptFactory.getPrimitive(recipientPublic)
        return primitive.encrypt(plaintext, contextInfo)
    }

    fun decryptFromSender(selfPrivate: KeysetHandle, ciphertext: ByteArray, contextInfo: ByteArray? = null): ByteArray {
        val primitive = HybridDecryptFactory.getPrimitive(selfPrivate)
        return primitive.decrypt(ciphertext, contextInfo)
    }
}