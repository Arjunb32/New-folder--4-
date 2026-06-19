package com.festphotobooth.booth.data

import com.festphotobooth.booth.model.BoothSession
import com.festphotobooth.booth.model.PhotoPackage
import com.festphotobooth.booth.model.UploadStatuses
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await

class FirebaseBoothRepository(
    private val db: FirebaseFirestore,
    private val eventId: String
) {
    private val eventRef = db.collection("events").document(eventId)

    suspend fun activePackages(): List<PhotoPackage> {
        val snapshot = eventRef.collection("packages")
            .whereEqualTo("active", true)
            .orderBy("displayOrder", Query.Direction.ASCENDING)
            .get()
            .await()

        return snapshot.documents.mapNotNull { document ->
            document.toPackage()
        }
    }

    fun listenToSession(
        sessionId: String,
        onSession: (BoothSession) -> Unit,
        onError: (Throwable) -> Unit
    ): ListenerRegistration {
        return eventRef.collection("sessions")
            .document(sessionId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError(error)
                    return@addSnapshotListener
                }
                val session = snapshot?.toObject(BoothSession::class.java)
                if (session != null) onSession(session)
            }
    }

    suspend fun pendingPaidSessionsForDevice(deviceId: String): List<BoothSession> {
        val snapshot = eventRef.collection("sessions")
            .whereEqualTo("deviceId", deviceId)
            .whereEqualTo("sessionStatus", "paid")
            .whereNotEqualTo("uploadStatus", UploadStatuses.UPLOADED)
            .orderBy("uploadStatus", Query.Direction.ASCENDING)
            .get()
            .await()

        return snapshot.documents.mapNotNull { it.toObject(BoothSession::class.java) }
    }

    private fun DocumentSnapshot.toPackage(): PhotoPackage? {
        val value = toObject(PhotoPackage::class.java) ?: return null
        return value.copy(packageId = id)
    }
}
