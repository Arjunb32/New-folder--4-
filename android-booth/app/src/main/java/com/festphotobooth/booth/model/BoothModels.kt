package com.festphotobooth.booth.model

import kotlinx.serialization.Serializable

@Serializable
data class EventConfig(
    val name: String = "",
    val active: Boolean = false,
    val boothCode: String = "B",
    val currentQueueNumber: Int = 0,
    val timezone: String = "Asia/Kolkata",
    val galleryExpiryDays: Int = 7,
    val slideshowEnabled: Boolean = true,
    val manualModeEnabled: Boolean = true
)

@Serializable
data class PhotoPackage(
    val packageId: String = "",
    val name: String = "",
    val amount: Int = 0,
    val currency: String = "INR",
    val photoCount: Int = 3,
    val delaySeconds: Int = 5,
    val countdownSeconds: Int = 3,
    val freeRetakes: Int = 1,
    val outputType: String = "collage",
    val active: Boolean = true,
    val displayOrder: Int = 0
)

@Serializable
data class LocalSessionMetadata(
    val sessionId: String,
    val eventId: String,
    val packageId: String,
    val amount: Int,
    val paymentMode: String,
    val photoCount: Int,
    val capturedAt: String,
    val uploadStatus: String,
    val token: String,
    val galleryToken: String,
    val galleryPin: String,
    val slideshowAllowed: Boolean,
    val delaySeconds: Int,
    val countdownSeconds: Int,
    val retakesUsed: Int = 0,
    val freeRetakeUsed: Boolean = false,
    val operatorOverrideRetake: Boolean = false,
    val syncStatus: String = "pending",
    val localFiles: List<String> = emptyList(),
    val replacedLocalFiles: List<String> = emptyList()
)

@Serializable
data class BoothSession(
    val sessionId: String = "",
    val eventId: String = "",
    val token: String? = null,
    val packageId: String = "",
    val amount: Int = 0,
    val currency: String = "INR",
    val paymentMode: String = "upi",
    val paymentStatus: String = "waiting_for_payment",
    val sessionStatus: String = "waiting_for_payment",
    val photoCount: Int = 0,
    val delaySeconds: Int = 5,
    val countdownSeconds: Int = 3,
    val retakesUsed: Int = 0,
    val freeRetakeUsed: Boolean = false,
    val operatorOverrideRetake: Boolean = false,
    val uploadStatus: String = "pending_upload",
    val printStatus: String = "uploading",
    val slideshowAllowed: Boolean = false,
    val galleryToken: String = "",
    val galleryPin: String = "",
    val deviceId: String = "",
    val operatorId: String? = null,
    val syncStatus: String = "synced"
)

object PaymentModes {
    const val UPI = "upi"
    const val CASH = "cash"
    const val OFFLINE_UPI = "offline_upi"
    const val FREE_VIP = "free_vip"
}

object SessionStatuses {
    const val WAITING_FOR_PAYMENT = "waiting_for_payment"
    const val PAID = "paid"
    const val COUNTDOWN = "countdown"
    const val CAPTURING = "capturing"
    const val PROCESSING = "processing"
    const val READY_FOR_DOWNLOAD = "ready_for_download"
    const val PAYMENT_FAILED = "payment_failed"
    const val PAYMENT_ISSUE = "payment_issue"
    const val EXPIRED = "expired"
}

object UploadStatuses {
    const val PENDING_UPLOAD = "pending_upload"
    const val UPLOADING = "uploading"
    const val UPLOADED = "uploaded"
    const val UPLOAD_FAILED = "upload_failed"
    const val RETRYING = "retrying"
}

