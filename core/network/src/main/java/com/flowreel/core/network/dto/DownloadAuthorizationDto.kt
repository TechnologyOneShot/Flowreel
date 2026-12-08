package com.flowreel.core.network.dto

import kotlinx.serialization.Serializable

/**
 * Section 54 — the ONLY thing that makes a download legal. The client never
 * fabricates this; it always comes back from `GET /downloads/{id}/authorization`
 * after the backend has checked entitlement, licensing, and region rules.
 * [downloadAllowed] = false must be respected unconditionally by the client.
 */
@Serializable
data class DownloadAuthorizationDto(
    val downloadAllowed: Boolean,
    val maxQuality: String? = null,
    val expiresAt: Long? = null,
    val fileName: String? = null,
    val mimeType: String? = null,
    val checksum: String? = null,
    val signedDownloadUrl: String? = null,
    val denialReason: String? = null,
)
