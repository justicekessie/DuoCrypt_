// app/src/main/java/com/duomessenger/logic/Pairing.kt
package com.duomessenger.logic

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

class Pairing(private val db: FirebaseFirestore, private val auth: FirebaseAuth) {
    private suspend fun uid() = auth.currentUser?.uid ?: error("Not signed in")

    suspend fun createInvite(): String {
        val code = (100000..999999).random().toString()
        val roomRef = db.collection("rooms").document()
        roomRef.set(mapOf(
            "members" to listOf(uid()),
            "createdAt" to System.currentTimeMillis(),
            "invite" to code
        )).await()
        db.collection("invites").document(code).set(mapOf(
            "roomId" to roomRef.id,
            "createdAt" to System.currentTimeMillis()
        )).await()
        return code
    }

    suspend fun joinWithCode(code: String) {
        val invite = db.collection("invites").document(code).get().await()
        require(invite.exists()) { "Invalid code" }
        val roomId = invite.getString("roomId")!!
        val roomRef = db.collection("rooms").document(roomId)
        roomRef.update("members", FieldValue.arrayUnion(uid())).await()

        // Ensure exactly two members
        val room = roomRef.get().await()
        val members = room.get("members") as List<*>
        require(members.size == 2) { "Room must have exactly two members" }

        db.collection("users").document(uid()).set(mapOf("roomId" to roomId), com.google.firebase.firestore.SetOptions.merge()).await()
        // Clean up invite
        db.collection("invites").document(code).delete().await()

        // Write roomId to the creator as well (if not set)
        val other = (members.first { it != uid() } as String)
        val otherDoc = db.collection("users").document(other).get().await()
        if (!otherDoc.contains("roomId")) {
            db.collection("users").document(other).set(mapOf("roomId" to roomId), com.google.firebase.firestore.SetOptions.merge()).await()
        }
    }
}