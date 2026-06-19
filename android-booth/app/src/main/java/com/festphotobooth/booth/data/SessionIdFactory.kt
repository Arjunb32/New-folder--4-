package com.festphotobooth.booth.data

import android.content.Context
import java.security.SecureRandom
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class SessionIdFactory(
    private val context: Context,
    private val boothCode: String
) {
    private val random = SecureRandom()
    private val prefs = context.getSharedPreferences("booth-ids", Context.MODE_PRIVATE)

    fun newLocalSessionId(): String {
        val timestamp = OffsetDateTime.now(ZoneId.of("Asia/Kolkata"))
            .format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        val suffix = random.nextInt(9000) + 1000
        return "LOCAL-$timestamp-$suffix"
    }

    fun nextLocalToken(): String {
        val next = prefs.getInt("localQueueNumber", 0) + 1
        prefs.edit().putInt("localQueueNumber", next).apply()
        return "$boothCode-${next.toString().padStart(2, '0')}"
    }

    fun galleryToken(): String = randomString(32)

    fun galleryPin(): String = (random.nextInt(9000) + 1000).toString()

    private fun randomString(length: Int): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
        return buildString(length) {
            repeat(length) {
                append(alphabet[random.nextInt(alphabet.length)])
            }
        }
    }
}

