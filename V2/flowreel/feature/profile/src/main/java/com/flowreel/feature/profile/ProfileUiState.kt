package com.flowreel.feature.profile

import com.flowreel.core.model.UserProfile
import com.flowreel.core.model.error.DomainError

data class ProfileUiState(
    val user: UserProfile = UserProfile(id = "", displayName = "Guest", avatarUrl = null, isSignedIn = false),
    val isSigningIn: Boolean = false,
    val signInError: DomainError? = null,
)
