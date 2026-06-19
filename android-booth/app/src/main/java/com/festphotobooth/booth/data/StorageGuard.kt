package com.festphotobooth.booth.data

data class StorageCheck(
    val availableBytes: Long,
    val warning: Boolean,
    val blocked: Boolean
) {
    val availableMb: Long = availableBytes / (1024L * 1024L)
}

object StorageGuard {
    private const val WARN_BELOW_BYTES = 500L * 1024L * 1024L
    private const val BLOCK_BELOW_BYTES = 200L * 1024L * 1024L

    fun check(availableBytes: Long): StorageCheck {
        return StorageCheck(
            availableBytes = availableBytes,
            warning = availableBytes < WARN_BELOW_BYTES,
            blocked = availableBytes < BLOCK_BELOW_BYTES
        )
    }
}

