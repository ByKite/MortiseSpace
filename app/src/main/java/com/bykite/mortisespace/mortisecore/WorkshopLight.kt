package com.bykite.mortisespace.mortisecore

import kotlin.math.ln

// Light sensors report lux. Compress the indoor range, clamping glare beyond 600 lux.
internal fun workshopLight(lux: Float): Float? =
    if (!lux.isFinite() || lux < 0f) null else ln(1f + lux.coerceAtMost(600f)/10f) / ln(61f)

// A sensor stuck at its boot value of zero is indistinguishable from an unlit room.
// Use system appearance until the first nonzero reading, then allow complete darkness.
internal fun ambientSample(previous: Float?, lux: Float): Float? {
    val value = workshopLight(lux) ?: return previous
    if (previous == null) return value.takeIf { it > 0f }
    return if (kotlin.math.abs(value - previous) < .035f) previous else value
}

internal fun timberExposure(day: Float): Vec3f {
    val dim = 1f - day.coerceIn(0f,1f)
    return Vec3f(1f-.37f*dim, 1f-.48f*dim, 1f-.59f*dim)
}
