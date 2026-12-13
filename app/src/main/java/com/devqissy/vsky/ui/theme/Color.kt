package com.devqissy.vsky.ui.theme

import androidx.compose.ui.graphics.Color

// Cosmic Sunset Backdrop Palette
val CosmicZenith = Color(0xFF040714)
val CosmicDeepIndigo = Color(0xFF0C1230)
val CosmicNebulaPurple = Color(0xFF231946)
val CosmicDuskPlum = Color(0xFF532356)
val CosmicSunsetRose = Color(0xFFB84364)
val CosmicSunsetAmber = Color(0xFFE97F4A)
val CosmicHorizonGold = Color(0xFFF9B872)
val CosmicHorizonGround = Color(0xFF070A18)

// Material 3 Cosmic Glass Surfaces
val GlassFill = Color(0xFF11142D).copy(alpha = 0.50f)
val GlassFillElevated = Color(0xFF191D3E).copy(alpha = 0.62f)
val GlassFillSoft = Color(0xFF141736).copy(alpha = 0.38f)
val GlassDialogBg = Color(0xF012142E)
val GlassRimLight = Color(0xFFFFFFFF).copy(alpha = 0.25f)
val GlassRimMid = Color(0xFFC4B5FD).copy(alpha = 0.16f)
val GlassRimDim = Color(0xFF818CF8).copy(alpha = 0.10f)

// Compatibility aliases used across screens
val SkyBg = CosmicZenith
val SkySurface = GlassFill
val SkySurfaceVariant = GlassFillSoft
val SkyOutline = GlassRimLight

// Cosmic Twilight & Lunar Starlight Accents
val SkyPrimary = Color(0xFFA5B4FC)      // Luminous starlight periwinkle-indigo
val SkyPrimaryDark = Color(0xFF4338CA)  // Deep nebula indigo
val SkySecondary = Color(0xFFC4B5FD)    // Soft cosmic amethyst-lavender
val SunsetAccent = Color(0xFFF6A86E)    // Warm twilight sunset gold-peach
val LunarWhite = Color(0xFFEEF2FF)      // Cool moonlight glow

// Semantic Status Accents (harmonized with twilight/cosmic sky)
val SkyGreen = Color(0xFF7DD3FC)        // Celestial sky-ice for low latency / healthy state
val SkyAmber = Color(0xFFFCD34D)        // Warm starlight amber
val SkyRed = Color(0xFFFB7185)          // Twilight rose-coral error

val SkyTextPrimary = Color(0xFFF8FAFC)
val SkyTextSecondary = Color(0xFFCBD5E1)
