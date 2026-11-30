package org.syriacplatform.audio.services

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.syriacplatform.audio.contracts.AudioPlayerBackend
import org.syriacplatform.audio.contracts.AudioService
import org.syriacplatform.audio.contracts.MediaResourceResolver
import org.syriacplatform.audio.models.AudioPlayerEvent
import org.syriacplatform.audio.models.MediaResource
import org.syriacplatform.audio.models.PlaybackState
import org.syriacplatform.audio.models.PlaybackStatus
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.common.types.PlatformError
import org.syriacplatform.common.types.RuntimeState
import org.syriacplatform.content.models.MediaAsset
import org.syriacplatform.kernel.ServiceMetadata

class DefaultAudioService(
    private val resourceResolver: MediaResourceResolver,
    private val playerBackend: AudioPlayerBackend
) : AudioService {

    override val metadata =
        ServiceMetadata(name = "Audio Service", version = "1.0")

    override var runtimeState = RuntimeState.NotInitialized
        private set

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var currentResource: MediaResource? = null
    private var pendingIntervalStartMs: Long? = null
    private var intervalEndMs: Long? = null

    init {
        playerBackend.setEventListener(::handlePlayerEvent)
    }

    override fun initialize() {
        runtimeState = RuntimeState.Ready
    }

    override fun shutdown() {
        if (runtimeState == RuntimeState.NotInitialized) {
            return
        }

        playerBackend.setEventListener(null)
        playerBackend.release()

        currentResource = null
        clearInterval()
        _state.value = PlaybackState()
        runtimeState = RuntimeState.NotInitialized
    }

    override fun playInterval(
        mediaAsset: MediaAsset,
        startMs: Long,
        endMs: Long
    ): Result<Unit> {
        if (startMs < 0L || endMs <= startMs) {
            return Result.Failure(
                PlatformError(
                    code = ErrorCode.INVALID_ARGUMENT,
                    message =
                        "Audio interval requires startMs >= 0 and endMs > startMs."
                )
            )
        }

        pendingIntervalStartMs = startMs
        intervalEndMs = endMs

        return when (val result = load(mediaAsset)) {
            is Result.Success -> Result.Success(Unit)
            is Result.Failure -> {
                clearInterval()
                result
            }
        }
    }

    override fun load(mediaAsset: MediaAsset): Result<Unit> {
        if (pendingIntervalStartMs == null) {
            clearInterval()
        }

        val readiness = requireReadyService()
        if (readiness is Result.Failure) return readiness

        val resource =
            when (val r = resourceResolver.resolve(mediaAsset)) {
                is Result.Success -> r.data
                is Result.Failure -> {
                    currentResource = null
                    _state.value = PlaybackState(
                        status = PlaybackStatus.Error,
                        mediaAssetId = mediaAsset.id
                    )
                    return r
                }
            }

        currentResource = resource
        _state.value = PlaybackState(
            status = PlaybackStatus.Loading,
            mediaAssetId = mediaAsset.id
        )

        val start = pendingIntervalStartMs
        val end = intervalEndMs
        return when (val r = if (playerBackend.supportsNativeIntervals && start != null && end != null) {
            playerBackend.prepareInterval(resource, start, end)
        } else playerBackend.prepare(resource)) {
            is Result.Success -> Result.Success(Unit)
            is Result.Failure -> {
                currentResource = null
                _state.value = _state.value.copy(status = PlaybackStatus.Error)
                r
            }
        }
    }

    override fun play(): Result<Unit> {
        val readiness = requireReadyService()
        if (readiness is Result.Failure) return readiness

        if (currentResource == null) {
            return invalidState(
                "Audio play requires a loaded media resource."
            )
        }

        val current =
            _state.value

        if (
            current.status ==
            PlaybackStatus.Playing
        ) {
            return Result.Success(Unit)
        }

        if (
            current.status ==
            PlaybackStatus.Ended
        ) {
            when (
                val seekResult =
                    playerBackend.seekTo(0L)
            ) {
                is Result.Success -> {
                    _state.value =
                        current.copy(
                            positionMs = 0L
                        )
                }

                is Result.Failure ->
                    return failPlayback(
                        seekResult
                    )
            }
        } else if (
            current.status !=
                PlaybackStatus.Ready &&
            current.status !=
                PlaybackStatus.Paused
        ) {
            return invalidState(
                "Audio cannot play from state ${current.status}."
            )
        }

        return when (
            val result =
                playerBackend.play()
        ) {
            is Result.Success ->
                Result.Success(Unit)

            is Result.Failure ->
                failPlayback(
                    result
                )
        }
    }
    override fun pause(): Result<Unit> {
        val readiness = requireReadyService()
        if (readiness is Result.Failure) return readiness

        val status =
            _state.value.status

        if (
            status ==
            PlaybackStatus.Paused
        ) {
            return Result.Success(Unit)
        }

        if (
            status !=
            PlaybackStatus.Playing
        ) {
            return invalidState(
                "Audio can pause only while playing."
            )
        }

        return when (
            val result =
                playerBackend.pause()
        ) {
            is Result.Success ->
                Result.Success(Unit)

            is Result.Failure ->
                failPlayback(
                    result
                )
        }
    }
    override fun stop(): Result<Unit> {
        val readiness = requireReadyService()
        if (readiness is Result.Failure) return readiness

        if (
            currentResource == null &&
            _state.value.status ==
                PlaybackStatus.Idle
        ) {
            return Result.Success(Unit)
        }

        return when (
            val result =
                playerBackend.stop()
        ) {
            is Result.Success -> {
                currentResource =
                    null

                clearInterval()

                _state.value =
                    PlaybackState()

                Result.Success(Unit)
            }

            is Result.Failure ->
                failPlayback(
                    result
                )
        }
    }
    override fun seekTo(positionMs: Long): Result<Unit> {
        val readiness = requireReadyService()
        if (readiness is Result.Failure) return readiness
        if (positionMs < 0L) {
            return Result.Failure(
                PlatformError(
                    code = ErrorCode.INVALID_ARGUMENT,
                    message = "Audio seek position cannot be negative."
                )
            )
        }

        val current = _state.value
        if (
            current.status != PlaybackStatus.Ready &&
            current.status != PlaybackStatus.Playing &&
            current.status != PlaybackStatus.Paused
        ) {
            return invalidState("Audio seek requires loaded media.")
        }

        return when (val r = playerBackend.seekTo(positionMs)) {
            is Result.Success -> {
                _state.value = current.copy(positionMs = positionMs)
                Result.Success(Unit)
            }
            is Result.Failure -> failPlayback(r)
        }
    }

    private fun handlePlayerEvent(event: AudioPlayerEvent) {
        if (currentResource == null) return

        _state.value =
            when (event) {
                is AudioPlayerEvent.Ready -> {
                    val startMs = pendingIntervalStartMs
                    if (startMs != null) {
                        pendingIntervalStartMs = null

                        when (val seekResult = playerBackend.seekTo(startMs)) {
                            is Result.Success -> {
                                _state.value =
                                    _state.value.copy(
                                        status = PlaybackStatus.Ready,
                                        durationMs = event.durationMs,
                                        positionMs = startMs
                                    )

                                when (val playResult = playerBackend.play()) {
                                    is Result.Success -> _state.value
                                    is Result.Failure -> {
                                        clearInterval()
                                        _state.value.copy(
                                            status = PlaybackStatus.Error
                                        )
                                    }
                                }
                            }

                            is Result.Failure -> {
                                clearInterval()
                                _state.value.copy(
                                    status = PlaybackStatus.Error
                                )
                            }
                        }
                    } else {
                        _state.value.copy(
                            status = PlaybackStatus.Ready,
                            durationMs = event.durationMs
                        )
                    }
                }
                AudioPlayerEvent.Playing ->
                    _state.value.copy(status = PlaybackStatus.Playing)
                AudioPlayerEvent.Paused ->
                    _state.value.copy(status = PlaybackStatus.Paused)
                AudioPlayerEvent.Ended -> {
                    clearInterval()
                    _state.value.copy(status = PlaybackStatus.Ended)
                }
                is AudioPlayerEvent.PositionChanged -> {
                    if (event.positionMs < 0L) {
                        _state.value
                    } else {
                        val endMs = intervalEndMs
                        if (
                            !playerBackend.supportsNativeIntervals && endMs != null &&
                            event.positionMs >= endMs
                        ) {
                            when (playerBackend.pause()) {
                                is Result.Success -> {
                                    clearInterval()
                                    _state.value.copy(
                                        status = PlaybackStatus.Paused,
                                        positionMs = endMs
                                    )
                                }

                                is Result.Failure -> {
                                    clearInterval()
                                    _state.value.copy(
                                        status = PlaybackStatus.Error
                                    )
                                }
                            }
                        } else {
                            _state.value.copy(
                                positionMs = event.positionMs
                            )
                        }
                    }
                }
                is AudioPlayerEvent.Error -> {
                    clearInterval()
                    _state.value.copy(status = PlaybackStatus.Error)
                }
            }
    }

    private fun clearInterval() {
        pendingIntervalStartMs = null
        intervalEndMs = null
    }

    private fun requireReadyService(): Result<Unit> =
        if (runtimeState == RuntimeState.Ready) Result.Success(Unit)
        else invalidState("Audio Service is not initialized.")

    private fun failPlayback(failure: Result.Failure): Result.Failure {
        _state.value = _state.value.copy(status = PlaybackStatus.Error)
        return failure
    }

    private fun invalidState(message: String): Result.Failure =
        Result.Failure(
            PlatformError(
                code = ErrorCode.INVALID_STATE,
                message = message
            )
        )
}
