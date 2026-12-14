package com.bykite.mortisespace.mortisecore

enum class ChallengePhase { DISASSEMBLY, DISASSEMBLY_COMPLETE, REASSEMBLY, MASTER_COMPLETE }

data class ChallengeRating(
    val stars: Int,
    val gradeZh: String,
    val summaryZh: String,
    val optimalSteps: Int,
    val attempts: Int,
    val blockedCount: Int,
    val hintCount: Int,
    val guidedDemoUsed: Boolean = false,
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
    val disassemblyAutoSteps: Int = 0,
    val reassemblyAutoSteps: Int = 0,
)

sealed class ChallengeActionOutcome {
    data class Extracted(val partId: String, val axis: PullAxis) : ChallengeActionOutcome()
    data class Inserted(val partId: String, val insertAxis: PullAxis) : ChallengeActionOutcome()
    data class Blocked(
        val sweep: SweepResult,
        val oppositeFreeTravelMm: Float,
        val isOrderTrap: Boolean,
        val blockerNameZh: String,
        val messageZh: String,
        val futureBlockedPartIds: List<String> = emptyList(),
        val futureBlockedSummaryZh: String = "",
        val lockDiagnosis: LockDiagnosis? = null,
    ) : ChallengeActionOutcome()
    object NoOp : ChallengeActionOutcome()
}

object ChallengeEngine {
    fun initialState() = ChallengeSessionState()

    fun attemptDisassemble(
        assembly: MortiseAssembly,
        current: ChallengeSessionState,
        partId: String,
        axis: PullAxis,
    ): Pair<ChallengeSessionState, ChallengeActionOutcome> {
        if (current.phase != ChallengePhase.DISASSEMBLY ||
            partId in current.removedParts ||
            current.removedParts.size >= assembly.parts.size - 1
        ) {
            return current to ChallengeActionOutcome.NoOp
        }
        val part = assembly.partById(partId) ?: return current to ChallengeActionOutcome.NoOp
        val fixed = assembly.parts.filterNot { it.id in current.removedParts || it.id == partId }
        val sweep = InterferenceEngine.checkAxialSweep(part, fixed, axis)
        val tried = current.copy(disassemblyAttempts = current.disassemblyAttempts + 1)
        if (!sweep.canPullOut) {
            val graph = AssemblyConstraintGraph.build(assembly)
            val diagnosis = graph.explainLock(partId, current.removedParts.keys, axis)
            return tried.copy(disassemblyBlocked = tried.disassemblyBlocked + 1) to
                blockedDisassemble(part, fixed, sweep, diagnosis)
        }
        val done = fixed.size == 1
        val next = tried.copy(
            removedParts = current.removedParts + (partId to axis),
            disassemblyHistory = current.disassemblyHistory + SolveStep(current.disassemblyHistory.size + 1, partId, axis),
            phase = if (done) ChallengePhase.DISASSEMBLY_COMPLETE else current.phase,
            disassemblyRating = if (done) {
                computeRating(
                    optimalSteps = assembly.parts.size - 1,
                    attempts = tried.disassemblyAttempts,
                    blockedCount = tried.disassemblyBlocked,
                    hintCount = tried.disassemblyHints,
                    autoSteps = tried.disassemblyAutoSteps,
                )
            } else null,
        )
        return next to ChallengeActionOutcome.Extracted(partId, axis)
    }

    fun startReassembly(assembly: MortiseAssembly, current: ChallengeSessionState): ChallengeSessionState {
        if (current.phase != ChallengePhase.DISASSEMBLY_COMPLETE ||
            current.removedParts.size != assembly.parts.size - 1 ||
            current.removedParts.keys.any { assembly.partById(it) == null }
        ) {
            return current
        }
        return current.copy(phase = ChallengePhase.REASSEMBLY)
    }

    fun attemptReassemble(
        assembly: MortiseAssembly,
        current: ChallengeSessionState,
        partId: String,
        insertAxis: PullAxis,
    ): Pair<ChallengeSessionState, ChallengeActionOutcome> {
        if (current.phase != ChallengePhase.REASSEMBLY || partId !in current.removedParts) {
            return current to ChallengeActionOutcome.NoOp
        }
        val part = assembly.partById(partId) ?: return current to ChallengeActionOutcome.NoOp
        val fixed = assembly.parts.filterNot { it.id in current.removedParts }
        val pullAxis = insertAxis.opposite()
        val sweep = InterferenceEngine.checkAxialSweep(part, fixed, pullAxis)
        val tried = current.copy(reassemblyAttempts = current.reassemblyAttempts + 1)
        val remaining = current.removedParts - partId
        val graph = AssemblyConstraintGraph.build(assembly)
        if (!sweep.canPullOut || !graph.canFinishReassembly(remaining.keys)) {
            return tried.copy(reassemblyBlocked = tried.reassemblyBlocked + 1) to
                blockedReassemble(assembly, part, fixed, sweep, current.removedParts.keys, graph)
        }
        val done = remaining.isEmpty()
        val next = tried.copy(
            removedParts = remaining,
            phase = if (done) ChallengePhase.MASTER_COMPLETE else current.phase,
            masterRating = if (done) {
                computeRating(
                    optimalSteps = 2 * (assembly.parts.size - 1),
                    attempts = tried.disassemblyAttempts + tried.reassemblyAttempts,
                    blockedCount = tried.disassemblyBlocked + tried.reassemblyBlocked,
                    hintCount = tried.disassemblyHints + tried.reassemblyHints,
                    autoSteps = tried.disassemblyAutoSteps + tried.reassemblyAutoSteps,
                )
            } else null,
        )
        return next to ChallengeActionOutcome.Inserted(partId, insertAxis)
    }

    private fun blockedDisassemble(
        part: MortisePart,
        fixed: List<MortisePart>,
        sweep: SweepResult,
        diagnosis: LockDiagnosis,
    ): ChallengeActionOutcome.Blocked {
        val name = fixed.find { it.id == sweep.blockedByPartId }?.displayNameZh.orEmpty()
        val opposite = InterferenceEngine.checkAxialSweep(part, fixed, sweep.axis.opposite())
        val message = diagnosis.summaryZh.ifBlank { "受 $name 阻挡，请换方向或调整次序。" }
        return ChallengeActionOutcome.Blocked(
            sweep = sweep,
            oppositeFreeTravelMm = opposite.freeTravelMm,
            isOrderTrap = false,
            blockerNameZh = name,
            messageZh = message,
            lockDiagnosis = diagnosis,
        )
    }

    private fun blockedReassemble(
        assembly: MortiseAssembly,
        part: MortisePart,
        fixed: List<MortisePart>,
        sweep: SweepResult,
        outsidePartIds: Set<String>,
        graph: AssemblyConstraintGraph,
    ): ChallengeActionOutcome.Blocked {
        val opposite = InterferenceEngine.checkAxialSweep(part, fixed, sweep.axis.opposite())
        if (sweep.canPullOut) {
            val futureIds = graph.findFutureDeadlockedParts(part.id, outsidePartIds)
            val futureNames = futureIds.mapNotNull { id ->
                assembly.partById(id)?.displayNameZh?.let { it.substringAfter("·", it) }
            }
            val partShort = part.displayNameZh.substringAfter("·", part.displayNameZh)
            val futureSummary = if (futureNames.isNotEmpty()) {
                "一步之后死锁预警：先装【$partShort】将永久锁死【${futureNames.joinToString("、")}】！"
            } else {
                "装配次序不对：先装【${part.displayNameZh}】会锁住后续构件，请换一件。"
            }
            val blockerLabel = futureNames.firstOrNull().orEmpty()
            return ChallengeActionOutcome.Blocked(
                sweep = sweep,
                oppositeFreeTravelMm = opposite.freeTravelMm,
                isOrderTrap = true,
                blockerNameZh = blockerLabel,
                messageZh = futureSummary,
                futureBlockedPartIds = futureIds,
                futureBlockedSummaryZh = futureSummary,
                lockDiagnosis = null,
            )
        }
        val name = fixed.find { it.id == sweep.blockedByPartId }?.displayNameZh.orEmpty()
        val diagnosis = graph.explainLock(part.id, outsidePartIds - part.id, sweep.axis)
        val message = "受 $name 阻挡，请换方向或调整次序。"
        return ChallengeActionOutcome.Blocked(
            sweep = sweep,
            oppositeFreeTravelMm = opposite.freeTravelMm,
            isOrderTrap = false,
            blockerNameZh = name,
            messageZh = message,
            lockDiagnosis = diagnosis,
        )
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

    fun recordHintUsed(current: ChallengeSessionState): ChallengeSessionState = when (current.phase) {
        ChallengePhase.DISASSEMBLY -> current.copy(disassemblyHints = current.disassemblyHints + 1)
        ChallengePhase.REASSEMBLY -> current.copy(reassemblyHints = current.reassemblyHints + 1)
        else -> current
    }

    fun recordAutoStepUsed(current: ChallengeSessionState): ChallengeSessionState = when (current.phase) {
        ChallengePhase.DISASSEMBLY -> current.copy(disassemblyAutoSteps = current.disassemblyAutoSteps + 1)
        ChallengePhase.REASSEMBLY -> current.copy(reassemblyAutoSteps = current.reassemblyAutoSteps + 1)
        else -> current
    }

    fun computeRating(
        optimalSteps: Int,
        attempts: Int,
        blockedCount: Int,
        hintCount: Int,
        autoSteps: Int = 0,
    ): ChallengeRating {
        if (autoSteps > 0) {
            return ChallengeRating(
                stars = 0,
                gradeZh = "示范演练",
                summaryZh = "使用示范 $autoSteps 步（不计自主三星，重置后可独立冲星）",
                optimalSteps = optimalSteps,
                attempts = attempts,
                blockedCount = blockedCount,
                hintCount = hintCount,
                guidedDemoUsed = true,
            )
        }
        val (stars, grade) = when {
            attempts == optimalSteps && blockedCount == 0 && hintCount == 0 -> 3 to "匠师"
            blockedCount <= 2 && hintCount <= 1 -> 2 to "熟手"
            else -> 1 to "初学"
        }
        return ChallengeRating(
            stars = stars,
            gradeZh = grade,
            summaryZh = "尝试 $attempts 次，最优 $optimalSteps 步，受阻 $blockedCount 次，提示 $hintCount 次",
            optimalSteps = optimalSteps,
            attempts = attempts,
            blockedCount = blockedCount,
            hintCount = hintCount,
            guidedDemoUsed = false,
        )
    }
}
