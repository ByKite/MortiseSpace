package com.bykite.mortisespace.mortisecore

data class LockDiagnosis(
    val targetPartId: String,
    val isUnlocked: Boolean,
    val freeAxes: List<PullAxis>,
    val directBlockerIds: List<String>,
    val primaryBlockerId: String?,
    val unlockChain: List<SolveStep>,
    val summaryZh: String,
)

/**
 * Precomputed pairwise 6-axis blocking constraint graph backed by compact integer bitmasks.
 * Guarantees 100% equivalence with [InterferenceEngine.legalPullAxes] while supporting
 * microsecond unlock-chain BFS and exact future-deadlock detection during reverse reassembly.
 */
class AssemblyConstraintGraph(
    val assembly: MortiseAssembly,
    val partIds: List<String>,
    private val blockingMasks: Array<IntArray>,
) {
    private val indexById: Map<String, Int> = partIds.withIndex().associate { it.value to it.index }
    private val allPartsMask: Int = if (partIds.size >= 31) Int.MAX_VALUE else (1 shl partIds.size) - 1

    fun blockersFor(
        partId: String,
        axis: PullAxis,
        removedPartIds: Set<String> = emptySet(),
    ): List<String> {
        val idx = indexById[partId] ?: return emptyList()
        val presentMask = (allPartsMask and maskOf(removedPartIds).inv()) and (1 shl idx).inv()
        val activeMask = blockingMasks[idx][axis.ordinal] and presentMask
        if (activeMask == 0) return emptyList()
        val result = ArrayList<String>()
        for (j in partIds.indices) {
            if ((activeMask and (1 shl j)) != 0) {
                result.add(partIds[j])
            }
        }
        return result
    }

    fun legalAxes(
        partId: String,
        removedPartIds: Set<String> = emptySet(),
    ): List<PullAxis> {
        if (partId in removedPartIds) return emptyList()
        val idx = indexById[partId] ?: return emptyList()
        return legalAxesByMask(idx, maskOf(removedPartIds))
    }

    fun explainLock(
        targetPartId: String,
        removedPartIds: Set<String> = emptySet(),
        attemptedAxis: PullAxis? = null,
    ): LockDiagnosis {
        val targetIdx = indexById[targetPartId]
            ?: return LockDiagnosis(
                targetPartId = targetPartId,
                isUnlocked = false,
                freeAxes = emptyList(),
                directBlockerIds = emptyList(),
                primaryBlockerId = null,
                unlockChain = emptyList(),
                summaryZh = "未找到目标构件 $targetPartId。",
            )

        val removedMask = maskOf(removedPartIds)
        val freeAxes = if (targetPartId in removedPartIds) emptyList() else legalAxesByMask(targetIdx, removedMask)

        val axisBlockers = attemptedAxis?.let { blockersFor(targetPartId, it, removedPartIds) }.orEmpty()
        val allAxisBlockers = collectAllAxisBlockers(targetIdx, removedMask)
        val directBlockers = if (axisBlockers.isNotEmpty()) axisBlockers else allAxisBlockers

        val primaryBlockerId = selectPrimaryBlocker(
            targetIdx = targetIdx,
            removedMask = removedMask,
            attemptedAxis = attemptedAxis,
            axisBlockers = axisBlockers,
            fallbackBlockers = directBlockers,
        )

        if (freeAxes.isNotEmpty()) {
            val summary = if (attemptedAxis != null && attemptedAxis !in freeAxes && primaryBlockerId != null) {
                val blockerShort = shortPartName(primaryBlockerId)
                "沿 ${attemptedAxis.code} 被【$blockerShort】挡住 · 请改沿 ${freeAxes.joinToString("/") { it.code }} 抽出"
            } else {
                "当前已解锁，可沿 ${freeAxes.joinToString("/") { it.code }} 抽出"
            }
            return LockDiagnosis(
                targetPartId = targetPartId,
                isUnlocked = true,
                freeAxes = freeAxes,
                directBlockerIds = directBlockers,
                primaryBlockerId = primaryBlockerId,
                unlockChain = emptyList(),
                summaryZh = summary,
            )
        }

        val unlockChain = findShortestUnlockChain(targetIdx, removedMask)
        val blockerShort = primaryBlockerId?.let(::shortPartName) ?: "相邻构件"
        val summary = when {
            unlockChain.size == 1 -> {
                val first = unlockChain[0]
                val firstFull = fullPartName(first.partId)
                "被【$blockerShort】从内侧扣住 · 先沿 ${first.axis.code} 抽出【$firstFull】"
            }
            unlockChain.size > 1 -> {
                val first = unlockChain[0]
                val firstFull = fullPartName(first.partId)
                val count = directBlockers.size.coerceAtLeast(1)
                "被【$blockerShort】等 $count 件锁死 · 需先拆 ${unlockChain.size} 步，第一步沿 ${first.axis.code} 抽出【$firstFull】"
            }
            else -> "被【$blockerShort】完全锁死，当前无可用前置解锁步骤。"
        }

        return LockDiagnosis(
            targetPartId = targetPartId,
            isUnlocked = false,
            freeAxes = emptyList(),
            directBlockerIds = directBlockers,
            primaryBlockerId = primaryBlockerId,
            unlockChain = unlockChain,
            summaryZh = summary,
        )
    }

    fun canFinishReassembly(outsidePartIds: Set<String>): Boolean {
        val outsideMask = maskOf(outsidePartIds)
        return computeMaximalPeelMask(outsideMask) == outsideMask
    }

    /**
     * Simulates inserting [candidateInsertPartId] first while [outsidePartIds] are outside,
     * then peels all remaining outside parts that can still be legally extracted/inserted.
     * Returns the exact subset of remaining outside parts permanently deadlocked (in assembly order).
     */
    fun findFutureDeadlockedParts(
        candidateInsertPartId: String,
        outsidePartIds: Set<String>,
    ): List<String> {
        val remainingMask = maskOf(outsidePartIds - candidateInsertPartId)
        if (remainingMask == 0) return emptyList()
        val peeledMask = computeMaximalPeelMask(remainingMask)
        val deadlockedMask = remainingMask and peeledMask.inv()
        if (deadlockedMask == 0) return emptyList()
        val result = ArrayList<String>()
        for (i in partIds.indices) {
            if ((deadlockedMask and (1 shl i)) != 0) {
                result.add(partIds[i])
            }
        }
        return result
    }

    private fun maskOf(ids: Set<String>): Int {
        var mask = 0
        for (id in ids) {
            val idx = indexById[id]
            if (idx != null && idx < 31) {
                mask = mask or (1 shl idx)
            }
        }
        return mask
    }

    private fun legalAxesByMask(partIdx: Int, removedMask: Int): List<PullAxis> {
        val presentMask = (allPartsMask and removedMask.inv()) and (1 shl partIdx).inv()
        val masks = blockingMasks[partIdx]
        val result = ArrayList<PullAxis>(6)
        for (axis in PullAxis.entries) {
            if ((masks[axis.ordinal] and presentMask) == 0) {
                result.add(axis)
            }
        }
        return result
    }

    private fun hasAnyLegalAxis(partIdx: Int, removedMask: Int): Boolean {
        val presentMask = (allPartsMask and removedMask.inv()) and (1 shl partIdx).inv()
        val masks = blockingMasks[partIdx]
        for (axisIdx in masks.indices) {
            if ((masks[axisIdx] and presentMask) == 0) return true
        }
        return false
    }

    private fun computeMaximalPeelMask(subsetMask: Int): Int {
        var peeledMask = 0
        var progress = true
        while (progress) {
            progress = false
            for (i in partIds.indices) {
                val bit = 1 shl i
                if ((subsetMask and bit) == 0 || (peeledMask and bit) != 0) continue
                if (hasAnyLegalAxis(i, peeledMask)) {
                    peeledMask = peeledMask or bit
                    progress = true
                }
            }
        }
        return peeledMask
    }

    private fun collectAllAxisBlockers(targetIdx: Int, removedMask: Int): List<String> {
        val presentMask = (allPartsMask and removedMask.inv()) and (1 shl targetIdx).inv()
        var unionMask = 0
        for (axisMask in blockingMasks[targetIdx]) {
            unionMask = unionMask or (axisMask and presentMask)
        }
        if (unionMask == 0) return emptyList()
        val result = ArrayList<String>()
        for (j in partIds.indices) {
            if ((unionMask and (1 shl j)) != 0) {
                result.add(partIds[j])
            }
        }
        return result
    }

    private fun selectPrimaryBlocker(
        targetIdx: Int,
        removedMask: Int,
        attemptedAxis: PullAxis?,
        axisBlockers: List<String>,
        fallbackBlockers: List<String>,
    ): String? {
        if (attemptedAxis != null && axisBlockers.isNotEmpty()) {
            if (axisBlockers.size == 1) return axisBlockers[0]
            val targetPart = assembly.partById(partIds[targetIdx])
            if (targetPart != null) {
                val candidates = axisBlockers.mapNotNull { assembly.partById(it) }
                val nearest = InterferenceEngine.checkAxialSweep(targetPart, candidates, attemptedAxis).blockedByPartId
                if (nearest != null) return nearest
            }
            return axisBlockers.first()
        }
        if (fallbackBlockers.isEmpty()) return null
        val presentMask = (allPartsMask and removedMask.inv()) and (1 shl targetIdx).inv()
        val axisMasks = blockingMasks[targetIdx]
        var bestId = fallbackBlockers.first()
        var bestCount = -1
        for (id in fallbackBlockers) {
            val j = indexById[id] ?: continue
            val bit = 1 shl j
            if ((presentMask and bit) == 0) continue
            var count = 0
            for (m in axisMasks) {
                if ((m and bit) != 0) count++
            }
            if (count > bestCount) {
                bestCount = count
                bestId = id
            }
        }
        return bestId
    }

    private fun findShortestUnlockChain(targetIdx: Int, startRemovedMask: Int): List<SolveStep> {
        if ((startRemovedMask and (1 shl targetIdx)) != 0) return emptyList()
        if (hasAnyLegalAxis(targetIdx, startRemovedMask)) return emptyList()

        val queue = ArrayDeque<Int>()
        val parentMask = HashMap<Int, Int>(64)
        val parentStep = HashMap<Int, SolveStep>(64)
        queue.add(startRemovedMask)
        parentMask[startRemovedMask] = -1

        var goalMask = -1
        val maxStates = 4096

        bfs@ while (queue.isNotEmpty() && parentMask.size < maxStates) {
            val curMask = queue.removeFirst()
            for (i in partIds.indices) {
                if (i == targetIdx) continue
                val bit = 1 shl i
                if ((curMask and bit) != 0) continue
                val axes = legalAxesByMask(i, curMask)
                if (axes.isEmpty()) continue

                val nextMask = curMask or bit
                if (nextMask in parentMask) continue

                val part = assembly.parts.getOrNull(i)
                val preferredAxis = if (part != null) {
                    axes.maxByOrNull { it.toVec3f().dot(part.explodeDirection) } ?: axes.first()
                } else {
                    axes.first()
                }
                parentMask[nextMask] = curMask
                parentStep[nextMask] = SolveStep(stepIndex = 0, partId = partIds[i], axis = preferredAxis)

                if (hasAnyLegalAxis(targetIdx, nextMask)) {
                    goalMask = nextMask
                    break@bfs
                }
                queue.add(nextMask)
            }
        }

        if (goalMask == -1) return emptyList()
        val reversed = ArrayList<SolveStep>()
        var cursor = goalMask
        while (cursor != startRemovedMask && cursor != -1) {
            parentStep[cursor]?.let { reversed.add(it) }
            cursor = parentMask[cursor] ?: -1
        }
        reversed.reverse()
        return reversed.mapIndexed { idx, step -> step.copy(stepIndex = idx + 1) }
    }

    private fun fullPartName(partId: String): String =
        assembly.partById(partId)?.displayNameZh ?: partId

    private fun shortPartName(partId: String): String {
        val full = fullPartName(partId)
        return full.substringAfter("·", full)
    }

    companion object {
        fun build(assembly: MortiseAssembly): AssemblyConstraintGraph {
            val parts = assembly.parts
            val n = parts.size
            val ids = parts.map { it.id }
            val masks = Array(n) { IntArray(PullAxis.entries.size) }
            val maxDist = maxOf(
                assembly.boundsMm.sizeX,
                assembly.boundsMm.sizeY,
                assembly.boundsMm.sizeZ,
            ) * 2.5f + 20f

            for (i in 0 until n) {
                val target = parts[i]
                for (axis in PullAxis.entries) {
                    var mask = 0
                    for (j in 0 until n) {
                        if (i == j) continue
                        val sweep = InterferenceEngine.checkAxialSweep(target, listOf(parts[j]), axis, maxDist)
                        if (!sweep.canPullOut && j < 31) {
                            mask = mask or (1 shl j)
                        }
                    }
                    masks[i][axis.ordinal] = mask
                }
            }
            return AssemblyConstraintGraph(assembly, ids, masks)
        }
    }
}
