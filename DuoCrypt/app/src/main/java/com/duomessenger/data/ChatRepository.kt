// app/src/main/java/com/duomessenger/data/ChatRepository.kt
package com.duomessenger.data

import com.duomessenger.crypto.Crypto
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

data class DuoMessage(
    val senderUid: String = "",
    val ciphertext: String = "",
    val ts: Long = System.currentTimeMillis()
)

class ChatRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val appContext: android.content.Context
) {
    private suspend fun myUid() = auth.currentUser?.uid ?: error("Not signed in")

    suspend fun ensureKeyUploaded() {
        val keyset = Crypto.loadOrCreateKeyset(appContext)
        val pubJson = Crypto.publicKeyToJson(keyset)
        val uid = myUid()
        db.collection("users").document(uid).set(mapOf(
            "publicKey" to pubJson
        ), com.google.firebase.firestore.SetOptions.merge()).await()
    }

    suspend fun getRoomId(): String {
        val uid = myUid()
        val doc = db.collection("users").document(uid).get().await()
        return doc.getString("roomId") ?: error("No room linked yet")
    }

    suspend fun sendMessage(roomId: String, text: String) {
        val uid = myUid()
        // Fetch partner public key
        val room = db.collection("rooms").document(roomId).get().await()
        val members = room.get("members") as List<*>
        val partnerUid = members.first { it != uid } as String
        val partner = db.collection("users").document(partnerUid).get().await()
        val partnerPub = partner.getString("publicKey") ?: error("Partner key missing")

        val partnerKey = Crypto.publicKeyFromJson(partnerPub)
        val ct = Crypto.encryptToRecipient(partnerKey, text.toByteArray())

        db.collection("rooms").document(roomId)
            .collection("messages")
            .add(DuoMessage(senderUid = uid, ciphertext = android.util.Base64.encodeToString(ct, android.util.Base64.NO_WRAP)))
            .await()
    }

    fun observeMessages(roomId: String) = callbackFlow<Result<List<Pair<Boolean, String>>>> {
        val uid = auth.currentUser?.uid
        val keyset = Crypto.loadOrCreateKeyset(appContext)
        val reg = db.collection("rooms").document(roomId)
            .collection("messages")
            .orderBy("ts")
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    trySend(Result.failure(err))
                    return@addSnapshotListener
                }
                val list = snap!!.documents.map { d ->
                    val sender = d.getString("senderUid")!!
                    val ctB64 = d.getString("ciphertext")!!
                    val ct = android.util.Base64.decode(ctB64, android.util.Base64.NO_WRAP)
                    val pt = try {
                        Crypto.decryptFromSender(keyset, ct)
                    } catch (e: Exception) {
                        // If not for me (e.g., partner's device key), display as undecipherable
                        "🔒".toByteArray()
                    }
                    val mine = sender == uid
                    mine to pt.decodeToString()
                }
                trySend(Result.success(list))
            }
        awaitClose { reg.remove() }
    }
}