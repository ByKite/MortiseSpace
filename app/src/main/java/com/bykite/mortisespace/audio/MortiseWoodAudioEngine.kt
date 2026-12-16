package com.bykite.mortisespace.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.bykite.mortisespace.mortisecore.MortiseSoundCue
import com.bykite.mortisespace.mortisecore.MortiseWoodSynth
import com.pico.spatial.audio.SpatialAudioTrackExtension
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.ui.platform.HandController
import com.pico.spatial.ui.platform.HandControllerHapticType
import com.pico.spatial.ui.platform.SpatialAudioEffectPlayer
import com.pico.spatial.ui.platform.SpatialHandControllerHaptic
import com.pico.spatial.ui.platform.SpatialSoundEffect
import java.lang.ref.WeakReference
import java.util.EnumMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

private const val TAG_AUDIO = "MortiseSpace"

/**
 * Pure-Kotlin 48 kHz spatial woodcraft acoustic engine.
 *
 * Streams procedural hardwood/brass PCM16 cues from [MortiseWoodSynth] on a single daemon
 * [AudioTrack] thread and attempts main-thread PICO OS 6 [SpatialAudioTrackExtension] entity
 * attachment so wood knocks, blocked thuds, and brass chimes anchor to the 3D timber bench.
 * Degrades silently to standard mono AudioTrack or headless silence without throwing.
 */
object MortiseWoodAudioEngine {

    private val worker = Executors.newSingleThreadExecutor { job ->
        Thread(job, "MortiseWoodAudio").apply { isDaemon = true }
    }
    private val mainHandler = runCatching { Handler(Looper.getMainLooper()) }.getOrNull()
    private val pcmCache = HashMap<Int, ShortArray>(24)
    private val lastPlayedMs = EnumMap<MortiseSoundCue, Long>(MortiseSoundCue::class.java)
    private val variantCounter = AtomicInteger(0)

    private var lastImpactMs = -500L
    private var track: AudioTrack? = null
    private var spatialExt: SpatialAudioTrackExtension? = null
    private var attachedEntityRef: WeakReference<Entity>? = null
    private var spatialAttachAttempted = false
    private var spatialAttached = false
    private var unavailable = false

    @Volatile
    private var generation = 0L

    @Volatile
    var muted: Boolean = false
        @Synchronized set(value) {
            if (field == value) return
            field = value
            if (value) {
                generation++
                worker.execute {
                    try {
                        track?.pause()
                        track?.flush()
                    } catch (t: Throwable) {
                        disable(t)
                    }
                }
            }
        }

    fun bindSpatialAnchorEntity(entity: Entity?) {
        attachedEntityRef = entity?.let { WeakReference(it) }
        spatialAttachAttempted = false
        val existingTrack = track
        if (entity != null && existingTrack != null) {
            attemptMainThreadSpatialAttach(entity, existingTrack)
        }
    }

    @Synchronized
    fun play(cue: MortiseSoundCue, slideMm: Float = 1f) {
        val now = runCatching { SystemClock.uptimeMillis() }.getOrElse { System.currentTimeMillis() }
        // Do not let an immediately following scrape interrupt the contact transient.
        if (cue == MortiseSoundCue.SLIDE_GRAIN && now - lastImpactMs < 95L) return
        val minInterval = when (cue) {
            MortiseSoundCue.SLIDE_GRAIN -> (112f - 44f * slideMm).coerceIn(52f, 112f).toLong()
            MortiseSoundCue.PICK_WOOD -> 50L
            MortiseSoundCue.BLOCKED_THUD -> 110L
            MortiseSoundCue.BRASS_CHIME -> 120L
            MortiseSoundCue.SNAP_LOCK -> 100L
        }
        val prev = lastPlayedMs[cue] ?: 0L
        if (now - prev < minInterval) return
        lastPlayedMs[cue] = now

        if (cue != MortiseSoundCue.SLIDE_GRAIN) {
            lastImpactMs = now
            runCatching { Log.e(TAG_AUDIO, "WOOD_AUDIO cue=${cue.name} muted=$muted spatial=$spatialAttached") }
        }
        if (muted || unavailable) return

        val variant = variantCounter.getAndIncrement() and 3
        val ticket = ++generation
        worker.execute {
            if (ticket != generation || unavailable || muted) return@execute
            try {
                val cacheKey = (cue.ordinal shl 3) or variant
                val pcm = pcmCache.getOrPut(cacheKey) { MortiseWoodSynth.synthesize(cue, variant) }
                if (ticket != generation || muted || pcm.isEmpty()) return@execute

                val output = track ?: createTrack().also { created ->
                    track = created
                    attachedEntityRef?.get()?.let { anchor ->
                        attemptMainThreadSpatialAttach(anchor, created)
                    }
                }
                if (output.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    output.play()
                }
                var offset = 0
                while (offset < pcm.size && ticket == generation && !muted) {
                    val chunk = minOf(512, pcm.size - offset)
                    val written = output.write(pcm, offset, chunk, AudioTrack.WRITE_BLOCKING)
                    if (written <= 0) {
                        throw IllegalStateException("AudioTrack.write returned $written")
                    }
                    offset += written
                }
            } catch (t: Throwable) {
                disable(t)
            }
        }
    }

    private fun attemptMainThreadSpatialAttach(entity: Entity, audioTrack: AudioTrack) {
        if (spatialAttachAttempted) return
        spatialAttachAttempted = true
        val handler = mainHandler ?: return
        handler.post {
            runCatching {
                val ext = spatialExt ?: SpatialAudioTrackExtension().also { spatialExt = it }
                ext.attachToEntityWithAudioTrack(entity, audioTrack)
                spatialAttached = true
                Log.e(TAG_AUDIO, "WOOD_AUDIO spatial attachment active on entity=${entity.getName()}")
            }.onFailure { err ->
                spatialAttached = false
                Log.e(TAG_AUDIO, "WOOD_AUDIO spatial attach fallback to mono AudioTrack: ${err.message}")
            }
        }
    }

    private fun createTrack(): AudioTrack {
        val rate = MortiseWoodSynth.SAMPLE_RATE_HZ
        val channel = AudioFormat.CHANNEL_OUT_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBytes = AudioTrack.getMinBufferSize(rate, channel, encoding)
        check(minBytes > 0) { "AudioTrack unavailable: minBytes=$minBytes" }
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(rate)
                    .setChannelMask(channel)
                    .setEncoding(encoding)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minBytes, 4096))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    private fun disable(t: Throwable) {
        unavailable = true
        runCatching { Log.e(TAG_AUDIO, "MortiseWoodAudioEngine degraded to silent: ${t.message}") }
        closeTrack()
    }

    private fun closeTrack() {
        runCatching { spatialExt?.release() }
        spatialExt = null
        spatialAttached = false
        runCatching { track?.stop() }
        runCatching { track?.release() }
        track = null
    }

    @Synchronized
    fun release() {
        generation++
        worker.execute {
            closeTrack()
            pcmCache.clear()
            unavailable = false
            spatialAttachAttempted = false
        }
    }
}

/**
 * 3-tier PICO OS 6 VCM controller haptics + system spatial UI feedback.
 * Safely no-ops on emulators or hand-tracking-only sessions without throwing.
 */
object MortiseTactileFeedback {

    private var lastRatchetMs = 0L

    fun onPickPart(haptic: SpatialHandControllerHaptic?, audio: SpatialAudioEffectPlayer?) {
        runCatching { haptic?.feedback(HandControllerHapticType.custom(70, 210, 14), HandController.Right) }
        runCatching { audio?.playSystem(SpatialSoundEffect.StateSelected) }
    }

    fun onSlideRatchet(haptic: SpatialHandControllerHaptic?) {
        val now = runCatching { SystemClock.uptimeMillis() }.getOrElse { System.currentTimeMillis() }
        if (now - lastRatchetMs < 65L) return
        lastRatchetMs = now
        runCatching { haptic?.feedback(HandControllerHapticType.custom(48, 185, 12), HandController.Right) }
    }

    fun onBlockedThud(haptic: SpatialHandControllerHaptic?, audio: SpatialAudioEffectPlayer?) {
        runCatching { haptic?.feedback(HandControllerHapticType.custom(220, 75, 65), HandController.Right) }
        runCatching { audio?.playSystem(SpatialSoundEffect.StateFailure) }
    }

    fun onExtractOrSnap(haptic: SpatialHandControllerHaptic?, audio: SpatialAudioEffectPlayer?) {
        runCatching { haptic?.feedback(HandControllerHapticType.custom(185, 260, 30), HandController.Right) }
        runCatching { audio?.playSystem(SpatialSoundEffect.StateSuccess) }
    }

    fun onUiClick(audio: SpatialAudioEffectPlayer?) {
        runCatching { audio?.playSystem(SpatialSoundEffect.OpClick) }
    }
}
