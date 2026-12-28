package com.example.data.connectivity

import com.example.data.model.ConnectionMethod
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AutoPairStatus(
    val isRunning: Boolean = false,
    val currentMethod: ConnectionMethod? = null,
    val attemptNumber: Int = 0,
    val maxAttemptsPerMethod: Int = AutoPairOrchestrator.MAX_ATTEMPTS_PER_METHOD,
    val cycleNumber: Int = 1,
    val statusMessage: String = "Ready for automatic pairing",
    val completedMethod: ConnectionMethod? = null,
    val stoppedBecausePaired: Boolean = false,
    val attemptLog: List<String> = emptyList()
)

/**
 * Pure Kotlin automatic pairing orchestrator:
 * - Tries each available free pairing method up to 3 times before switching.
 * - Cycles across BLE -> Wi-Fi Direct -> Local Wi-Fi/Hotspot -> QR Code -> Invite Code -> Google Sign-In
 *   with bounded backoff delays until a verified authenticated connection succeeds.
 * - Immediately stops ALL alternative pairing attempts as soon as pairing succeeds.
 * - Prevents duplicate pairing if an active connection already exists.
 */
class AutoPairOrchestrator(
    private val methods: List<ConnectionMethod> = DEFAULT_METHOD_ORDER,
    private val maxAttemptsPerMethod: Int = MAX_ATTEMPTS_PER_METHOD,
    private val retryDelayMillis: Long = DEFAULT_RETRY_DELAY_MS
) {
    private val _state = MutableStateFlow(AutoPairStatus(maxAttemptsPerMethod = maxAttemptsPerMethod))
    val state: StateFlow<AutoPairStatus> = _state.asStateFlow()

    @Volatile
    private var cancelled: Boolean = false

    fun stop() {
        cancelled = true
        val prev = _state.value
        _state.value = prev.copy(
            isRunning = false,
            statusMessage = if (prev.stoppedBecausePaired) prev.statusMessage else "Automatic pairing stopped"
        )
    }

    /**
     * Runs the 3-attempts-per-method cycling loop.
     * [tryMethodOnce] returns `true` only once verified authenticated pairing is established.
     * [isAlreadyPaired] stops all alternative attempts immediately to prevent duplicate pairing.
     */
    suspend fun runUntilPaired(
        isAlreadyPaired: () -> Boolean,
        tryMethodOnce: suspend (method: ConnectionMethod, attempt: Int) -> Boolean,
        maxCycles: Int = 1
    ): ConnectionMethod? {
        cancelled = false
        if (isAlreadyPaired()) {
            _state.value = AutoPairStatus(
                isRunning = false,
                stoppedBecausePaired = true,
                statusMessage = "Already paired — duplicate pairing skipped"
            )
            return null
        }

        val logs = mutableListOf<String>()
        for (cycle in 1..maxCycles) {
            for (method in methods) {
                for (attempt in 1..maxAttemptsPerMethod) {
                    if (cancelled) return null
                    if (isAlreadyPaired()) {
                        _state.value = _state.value.copy(
                            isRunning = false,
                            stoppedBecausePaired = true,
                            statusMessage = "Verified connection established — stopped remaining attempts",
                            attemptLog = logs.toList()
                        )
                        return _state.value.completedMethod
                    }

                    val msg = "Cycle $cycle: Trying ${method.label} (attempt $attempt/$maxAttemptsPerMethod)…"
                    logs.add(msg)
                    _state.value = AutoPairStatus(
                        isRunning = true,
                        currentMethod = method,
                        attemptNumber = attempt,
                        maxAttemptsPerMethod = maxAttemptsPerMethod,
                        cycleNumber = cycle,
                        statusMessage = msg,
                        attemptLog = logs.takeLast(18)
                    )

                    val succeeded = tryMethodOnce(method, attempt)
                    if (succeeded || isAlreadyPaired()) {
                        cancelled = true
                        val doneMsg = "Connected via ${method.label} (attempt $attempt/$maxAttemptsPerMethod). All other methods stopped."
                        logs.add(doneMsg)
                        _state.value = AutoPairStatus(
                            isRunning = false,
                            currentMethod = method,
                            attemptNumber = attempt,
                            maxAttemptsPerMethod = maxAttemptsPerMethod,
                            cycleNumber = cycle,
                            completedMethod = method,
                            stoppedBecausePaired = true,
                            statusMessage = doneMsg,
                            attemptLog = logs.takeLast(18)
                        )
                        return method
                    }

                    if (attempt < maxAttemptsPerMethod && retryDelayMillis > 0L && !cancelled) {
                        delay(retryDelayMillis)
                    }
                }
                if (!cancelled) {
                    logs.add("${method.label}: $maxAttemptsPerMethod attempts unsuccessful — switching to next method.")
                }
            }
        }

        _state.value = _state.value.copy(
            isRunning = false,
            statusMessage = "Cycle complete — no verified partner yet. Tap Start Auto-Pair to retry.",
            attemptLog = logs.takeLast(18)
        )
        return null
    }

    companion object {
        const val MAX_ATTEMPTS_PER_METHOD = 3
        const val DEFAULT_RETRY_DELAY_MS = 1800L

        val DEFAULT_METHOD_ORDER = listOf(
            ConnectionMethod.BLE,
            ConnectionMethod.WIFI_DIRECT,
            ConnectionMethod.LOCAL_HOTSPOT,
            ConnectionMethod.QR_CODE,
            ConnectionMethod.INVITE_CODE,
            ConnectionMethod.GOOGLE_SIGN_IN
        )
    }
}
