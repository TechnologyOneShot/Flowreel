package com.flowreel.core.model

/**
 * Lives in :core:model (not :core:designsystem) on purpose: SettingsRepository
 * in :core:data needs this type too, and data-layer code must not depend on
 * a UI-facing module. designsystem depends on model, never the reverse.
 */
enum class ThemeMode { SYSTEM, LIGHT, DARK }
