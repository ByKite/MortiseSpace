package com.bykite.mortisespace.mortisecore

enum class ChallengePhase { DISASSEMBLY, DISASSEMBLY_COMPLETE, REASSEMBLY, MASTER_COMPLETE }

data class ChallengeRating(
    val stars: Int, val gradeZh: String, val summaryZh: String, val optimalSteps: Int,
    val attempts: Int, val blockedCount: Int, val hintCount: Int,
)

data class ChallengeSessionState(
    val phase: ChallengePhase = ChallengePhase.DISASSEMBLY,
    val removedParts: Map<String, PullAxis> = emptyMap(),
    val disassemblyHistory: List<SolveStep> = emptyList(),
    val disassemblyAttempts: Int = 0,
    val disassemblyBlocked: Int = 0,
    val disassemblyHints: Int = 0,
    val reassemblyAttempts: Int = 0,
    val reassemblyBlocked: Int = 0,
    val reassemblyHints: Int = 0,
    val disassemblyRating: ChallengeRating? = null,
    val masterRating: ChallengeRating? = null,
)

sealed class ChallengeActionOutcome {
    data class Extracted(val partId: String, val axis: PullAxis) : ChallengeActionOutcome()
    data class Inserted(val partId: String, val insertAxis: PullAxis) : ChallengeActionOutcome()
    data class Blocked(
        val sweep: SweepResult, val oppositeFreeTravelMm: Float, val isOrderTrap: Boolean,
        val blockerNameZh: String, val messageZh: String,
    ) : ChallengeActionOutcome()
    object NoOp : ChallengeActionOutcome()
}

object ChallengeEngine {
    fun initialState() = ChallengeSessionState()

    fun attemptDisassemble(
        assembly: MortiseAssembly, current: ChallengeSessionState, partId: String, axis: PullAxis,
    ): Pair<ChallengeSessionState, ChallengeActionOutcome> {
        if (current.phase != ChallengePhase.DISASSEMBLY || partId in current.removedParts ||
            current.removedParts.size >= assembly.parts.size - 1) return current to ChallengeActionOutcome.NoOp
        val part = assembly.partById(partId) ?: return current to ChallengeActionOutcome.NoOp
        val fixed = assembly.parts.filterNot { it.id in current.removedParts || it.id == partId }
        val sweep = InterferenceEngine.checkAxialSweep(part, fixed, axis)
        val tried = current.copy(disassemblyAttempts = current.disassemblyAttempts + 1)
        if (!sweep.canPullOut) return tried.copy(disassemblyBlocked = tried.disassemblyBlocked + 1) to
            blocked(part, fixed, sweep)
        val done = fixed.size == 1
        val next = tried.copy(
            removedParts = current.removedParts + (partId to axis),
            disassemblyHistory = current.disassemblyHistory + SolveStep(current.disassemblyHistory.size + 1, partId, axis),
            phase = if (done) ChallengePhase.DISASSEMBLY_COMPLETE else current.phase,
            disassemblyRating = if (done) computeRating(assembly.parts.size - 1, tried.disassemblyAttempts,
                tried.disassemblyBlocked, tried.disassemblyHints) else null,
        )
        return next to ChallengeActionOutcome.Extracted(partId, axis)
    }

    fun startReassembly(assembly: MortiseAssembly, current: ChallengeSessionState): ChallengeSessionState {
        if (current.phase != ChallengePhase.DISASSEMBLY_COMPLETE || current.removedParts.size != assembly.parts.size - 1 ||
            current.removedParts.keys.any { assembly.partById(it) == null }) return current
        return current.copy(phase = ChallengePhase.REASSEMBLY)
    }

    fun attemptReassemble(
        assembly: MortiseAssembly, current: ChallengeSessionState, partId: String, insertAxis: PullAxis,
    ): Pair<ChallengeSessionState, ChallengeActionOutcome> {
        if (current.phase != ChallengePhase.REASSEMBLY || partId !in current.removedParts)
            return current to ChallengeActionOutcome.NoOp
        val part = assembly.partById(partId) ?: return current to ChallengeActionOutcome.NoOp
        val fixed = assembly.parts.filterNot { it.id in current.removedParts }
        val sweep = InterferenceEngine.checkAxialSweep(part, fixed, insertAxis.opposite())
        val tried = current.copy(reassemblyAttempts = current.reassemblyAttempts + 1)
        val remaining = current.removedParts - partId
        if (!sweep.canPullOut || !canFinish(assembly, remaining.keys)) {
            return tried.copy(reassemblyBlocked = tried.reassemblyBlocked + 1) to blocked(part, fixed, sweep)
        }
        val done = remaining.isEmpty()
        val next = tried.copy(
            removedParts = remaining,
            phase = if (done) ChallengePhase.MASTER_COMPLETE else current.phase,
            masterRating = if (done) computeRating(2 * (assembly.parts.size - 1),
                tried.disassemblyAttempts + tried.reassemblyAttempts, tried.disassemblyBlocked + tried.reassemblyBlocked,
                tried.disassemblyHints + tried.reassemblyHints) else null,
        )
        return next to ChallengeActionOutcome.Inserted(partId, insertAxis)
    }

    private fun blocked(part: MortisePart, fixed: List<MortisePart>, sweep: SweepResult): ChallengeActionOutcome.Blocked {
        val name = fixed.find { it.id == sweep.blockedByPartId }?.displayNameZh.orEmpty()
        val opposite = InterferenceEngine.checkAxialSweep(part, fixed, sweep.axis.opposite())
        val message = if (sweep.canPullOut) "装配次序不对：先装此件会锁住后续构件，请换一件。" else "受 $name 阻挡，请换方向或调整次序。"
        return ChallengeActionOutcome.Blocked(sweep, opposite.freeTravelMm, sweep.canPullOut, name, message)
    }

    // Extraction only removes obstacles, so any currently legal removal preserves a valid continuation.
    private fun canFinish(assembly: MortiseAssembly, outside: Set<String>): Boolean {
        val removed = mutableSetOf<String>()
        while (removed.size < outside.size) {
            val id = outside.firstOrNull { it !in removed && InterferenceEngine.legalPullAxes(assembly, it, removed).isNotEmpty() }
                ?: return false
            removed.add(id)
        }
        return true
    }

    fun nextHint(assembly: MortiseAssembly, current: ChallengeSessionState): Pair<String, PullAxis>? {
        val outside = current.removedParts
        when (current.phase) {
            ChallengePhase.DISASSEMBLY -> for (part in assembly.parts) {
                val axis = InterferenceEngine.legalPullAxes(assembly, part.id, outside.keys)
                    .maxByOrNull { it.toVec3f().dot(part.explodeDirection) } ?: continue
                return part.id to axis
            }
            ChallengePhase.REASSEMBLY -> for (id in outside.keys.reversed()) {
                val remaining = outside.keys - id
                val axes = InterferenceEngine.legalPullAxes(assembly, id, remaining)
                if (axes.isNotEmpty() && canFinish(assembly, remaining)) {
                    val pull = outside.getValue(id).takeIf { it in axes } ?: axes.first()
                    return id to pull.opposite()
                }
            }
            else -> return null
        }
        return null
    }

    fun recordHintUsed(current: ChallengeSessionState) = when (current.phase) {
        ChallengePhase.DISASSEMBLY -> current.copy(disassemblyHints = current.disassemblyHints + 1)
        ChallengePhase.REASSEMBLY -> current.copy(reassemblyHints = current.reassemblyHints + 1)
        else -> current
    }

    fun computeRating(optimalSteps: Int, attempts: Int, blockedCount: Int, hintCount: Int): ChallengeRating {
        val (stars, grade) = when {
            attempts == optimalSteps && blockedCount == 0 && hintCount == 0 -> 3 to "匠师"
            blockedCount <= 2 && hintCount <= 1 -> 2 to "熟手"
            else -> 1 to "初学"
        }
        return ChallengeRating(stars, grade, "尝试 $attempts 次，最优 $optimalSteps 步，受阻 $blockedCount 次，提示 $hintCount 次",
            optimalSteps, attempts, blockedCount, hintCount)
    }
}
