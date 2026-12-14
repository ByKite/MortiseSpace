package com.bykite.mortisespace.mortisecore

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.tan

object MortiseJointFactory {

    private data class BuiltJoint(
        val parts: List<MortisePart>,
        val effectiveDovetailAngleDeg: Float,
        val minWallThicknessMm: Float,
    )

    fun generate(type: JointType, rawParams: JointParams = JointParams()): MortiseAssembly {
        val params = rawParams.validated()
        val built = when (type) {
            JointType.STRAIGHT_TENON -> buildStraightTenon(params)
            JointType.DOVETAIL -> buildHalfBlindDovetail(params)
            JointType.CROSS_HALF_LAP -> buildCrossHalfLap(params)
            JointType.ZONGJIAO_CORNER -> buildZongjiaoCorner(params)
            JointType.LUBAN_LOCK_6 -> buildLubanLock6(params)
            JointType.WEDGED_SCARF -> buildWedgedScarf(params)
            JointType.SONG_DOUGONG -> buildSongDougong(params)
        }
        return centerAssembly(
            type = type,
            params = params,
            parts = built.parts,
            effectiveDovetailAngleDeg = built.effectiveDovetailAngleDeg,
            minWallThicknessMm = built.minWallThicknessMm,
        )
    }

    private fun centerAssembly(
        type: JointType,
        params: JointParams,
        parts: List<MortisePart>,
        effectiveDovetailAngleDeg: Float = params.dovetailAngleDeg,
        minWallThicknessMm: Float = params.beamWidthMm * 0.16f,
    ): MortiseAssembly {
        var totalBounds = parts.first().mesh.boundsMm
        for (i in 1 until parts.size) {
            totalBounds = totalBounds.union(parts[i].mesh.boundsMm)
        }
        val offset = -totalBounds.center
        val centeredParts = parts.map { it.translated(offset) }
        val centeredBounds = totalBounds.translated(offset)
        return MortiseAssembly(
            type = type,
            params = params,
            parts = centeredParts,
            boundsMm = centeredBounds,
            effectiveDovetailAngleDeg = effectiveDovetailAngleDeg,
            minWallThicknessMm = minWallThicknessMm,
        )
    }

    /**
     * 1. Straight Mortise & Tenon (直榫)
     * Black Walnut vertical post + Rosewood horizontal tenon rail.
     * Supports both semi-blind mortise (tenonLengthRatio < 0.96) and through-mortise (>= 0.96).
     * Unique pull axis for rail: +X.
     */
    private fun buildStraightTenon(params: JointParams): BuiltJoint {
        val w = params.beamWidthMm
        val halfW = w * 0.5f
        val tol = params.toleranceMm
        val postHalfH = w * 1.65f
        val railLen = w * 2.05f

        val tenonLen = (w * params.tenonLengthRatio).coerceIn(w * 0.45f, w * 1.15f)
        val isThrough = tenonLen >= w * 0.96f
        val tenonHalfH = w * 0.30f
        val tenonHalfT = w * 0.18f

        // Post (立柱) with mortise cavity entering from +X face
        val mortiseFloorX = (halfW - tenonLen).coerceIn(-halfW + w * 0.08f, halfW - w * 0.35f)
        val postXs = if (isThrough) {
            floatArrayOf(-halfW, halfW)
        } else {
            floatArrayOf(-halfW, mortiseFloorX, halfW)
        }
        val postYs = floatArrayOf(-postHalfH, -tenonHalfH, tenonHalfH, postHalfH)
        val postZs = floatArrayOf(-halfW, -tenonHalfT, tenonHalfT, halfW)
        val postGrid = RectGridPart(postXs, postYs, postZs)

        for (ix in 0 until postGrid.nx) {
            for (iy in 0 until postGrid.ny) {
                for (iz in 0 until postGrid.nz) {
                    val isMortiseCell = (iy == 1 && iz == 1) && (isThrough || ix == 1)
                    if (!isMortiseCell) {
                        postGrid.set(ix, iy, iz, true)
                    }
                }
            }
        }

        // Rail (横枨) with shoulder at +halfW + tol and tenon tongue extending into mortise
        val shoulderX = halfW + tol
        val tipX = if (isThrough) {
            (halfW - tenonLen).coerceAtMost(-halfW - w * 0.02f)
        } else {
            (postXs[1] + tol).coerceAtMost(shoulderX - w * 0.25f)
        }
        val maleHalfH = (tenonHalfH - tol).coerceAtLeast(2.0f)
        val maleHalfT = (tenonHalfT - tol).coerceAtLeast(1.8f)

        val railXs = floatArrayOf(tipX, shoulderX, shoulderX + railLen)
        val railYs = floatArrayOf(-halfW, -maleHalfH, maleHalfH, halfW)
        val railZs = floatArrayOf(-halfW, -maleHalfT, maleHalfT, halfW)
        val railGrid = RectGridPart(railXs, railYs, railZs)

        for (ix in 0 until railGrid.nx) {
            for (iy in 0 until railGrid.ny) {
                for (iz in 0 until railGrid.nz) {
                    val isTenonCol = ix == 0 && iy == 1 && iz == 1
                    val isShankCol = ix == 1
                    if (isTenonCol || isShankCol) {
                        railGrid.set(ix, iy, iz, true)
                    }
                }
            }
        }

        val cheekWall = halfW - tenonHalfT
        val minWall = if (isThrough) cheekWall else minOf(cheekWall, mortiseFloorX + halfW)
        val explodeDist = w * 1.45f
        val parts = listOf(
            MortisePart(
                id = "post",
                displayNameZh = "黑胡桃·立柱",
                roleZh = "卯眼主柱",
                species = WoodSpecies.BLACK_WALNUT,
                grainAxis = GrainAxis.Y,
                explodeDirection = Vec3f(-1f, 0f, 0f),
                explodeDistanceMm = explodeDist * 0.45f,
                mesh = postGrid.buildMesh(GrainAxis.Y),
                colliders = postGrid.buildMergedColliders(),
            ),
            MortisePart(
                id = "rail",
                displayNameZh = "花梨木·横枨",
                roleZh = "方榫构件",
                species = WoodSpecies.ROSEWOOD,
                grainAxis = GrainAxis.X,
                explodeDirection = Vec3f(1f, 0f, 0f),
                explodeDistanceMm = explodeDist,
                mesh = railGrid.buildMesh(GrainAxis.X),
                colliders = railGrid.buildMergedColliders(),
            ),
        )
        return BuiltJoint(
            parts = parts,
            effectiveDovetailAngleDeg = params.dovetailAngleDeg,
            minWallThicknessMm = minWall.coerceAtLeast(1.0f),
        )
    }

    /**
     * 2. Half-Blind Dovetail Joint (半暗燕尾榫)
     * Uses exact 2.5D StructuredQuadComplexZ so sloped cheeks are 100% watertight with
     * exact perpendicular tolerance clearance `tol / cos(theta)` and bottom blind cap.
     * Unique pull axis for tail board: +Z (blocked along -X by dovetail taper!).
     */
    private fun buildHalfBlindDovetail(params: JointParams): BuiltJoint {
        val w = params.beamWidthMm
        val tol = params.toleranceMm
        val boardThickZ = w
        val boardWidthY = w * 1.65f
        val halfB = boardWidthY * 0.5f
        val halfH = boardThickZ * 0.5f
        val capZ = boardThickZ * 0.24f

        val normRatio = ((params.tenonLengthRatio - JointParams.MIN_TENON_RATIO) /
            (JointParams.MAX_TENON_RATIO - JointParams.MIN_TENON_RATIO)).coerceIn(0f, 1f)
        val tenonLen = w * (0.62f + 0.38f * normRatio)
        val socketLen = tenonLen + w * 0.48f
        val shankLen = w * 1.45f

        val yNeck = boardWidthY * 0.17f
        val minSafeWall = w * 0.16f
        val maxSocketTipY = (halfB - minSafeWall).toDouble()
        val xSockMid = tenonLen + tol

        val requestedRad = params.dovetailAngleDeg * (PI / 180.0)
        fun socketTipY(thetaRad: Double): Double =
            yNeck.toDouble() + tol.toDouble() / cos(thetaRad) + xSockMid.toDouble() * tan(thetaRad)

        val effectiveAngleRad = if (socketTipY(requestedRad) <= maxSocketTipY) {
            requestedRad
        } else {
            var lo = 0.0
            var hi = requestedRad
            repeat(48) {
                val mid = 0.5 * (lo + hi)
                if (socketTipY(mid) <= maxSocketTipY) lo = mid else hi = mid
            }
            lo
        }
        val effectiveAngleDeg = (effectiveAngleRad * 180.0 / PI).toFloat().coerceAtMost(params.dovetailAngleDeg)
        val tanEff = tan(effectiveAngleRad).toFloat()
        val cosEff = cos(effectiveAngleRad).toFloat()

        // Exact parallel sloped cheeks with perpendicular clearance == tol
        val cheekTolY = tol / cosEff
        val yTip = yNeck + tenonLen * tanEff
        val yNeckS = yNeck + cheekTolY
        val yTipS = yNeckS + xSockMid * tanEff
        val minWallThicknessMm = (halfB - yTipS).coerceAtLeast(0f)

        // Socket board (Black Walnut) on x in [0, socketLen]
        val sockVerts = arrayOf(
            arrayOf(Vec2f(0f, -halfB), Vec2f(0f, -yNeckS), Vec2f(0f, yNeckS), Vec2f(0f, halfB)),
            arrayOf(Vec2f(xSockMid, -halfB), Vec2f(xSockMid, -yTipS), Vec2f(xSockMid, yTipS), Vec2f(xSockMid, halfB)),
            arrayOf(Vec2f(socketLen, -halfB), Vec2f(socketLen, -yTipS), Vec2f(socketLen, yTipS), Vec2f(socketLen, halfB)),
        )
        val sockZ = floatArrayOf(-halfH, -halfH + capZ, halfH)
        val sockComplex = StructuredQuadComplexZ(cols = 2, rows = 3, verticesXY = sockVerts, zSlices = sockZ)
        for (c in 0 until 2) {
            for (r in 0 until 3) {
                // Layer 0 (blind bottom cap): solid across all 6 quads
                sockComplex.setOccupied(c, r, 0, true)
                // Layer 1 (upper socket): open trapezoidal pocket at (c=0, r=1)
                if (!(c == 0 && r == 1)) {
                    sockComplex.setOccupied(c, r, 1, true)
                }
            }
        }

        // Tail board (Rosewood) on x in [-shankLen, tenonLen]
        val hasBridge = tol > 1e-4f
        val tailVerts = if (hasBridge) {
            arrayOf(
                arrayOf(Vec2f(-shankLen, -halfB), Vec2f(-shankLen, -yNeck), Vec2f(-shankLen, yNeck), Vec2f(-shankLen, halfB)),
                arrayOf(Vec2f(-tol, -halfB), Vec2f(-tol, -yNeck), Vec2f(-tol, yNeck), Vec2f(-tol, halfB)),
                arrayOf(Vec2f(0f, -halfB), Vec2f(0f, -yNeck), Vec2f(0f, yNeck), Vec2f(0f, halfB)),
                arrayOf(Vec2f(tenonLen, -halfB), Vec2f(tenonLen, -yTip), Vec2f(tenonLen, yTip), Vec2f(tenonLen, halfB)),
            )
        } else {
            arrayOf(
                arrayOf(Vec2f(-shankLen, -halfB), Vec2f(-shankLen, -yNeck), Vec2f(-shankLen, yNeck), Vec2f(-shankLen, halfB)),
                arrayOf(Vec2f(0f, -halfB), Vec2f(0f, -yNeck), Vec2f(0f, yNeck), Vec2f(0f, halfB)),
                arrayOf(Vec2f(tenonLen, -halfB), Vec2f(tenonLen, -yTip), Vec2f(tenonLen, yTip), Vec2f(tenonLen, halfB)),
            )
        }
        val tailCols = tailVerts.size - 1
        val tailZ = floatArrayOf(-halfH, -halfH + capZ + tol, halfH)
        val tailComplex = StructuredQuadComplexZ(cols = tailCols, rows = 3, verticesXY = tailVerts, zSlices = tailZ)
        for (r in 0 until 3) {
            // Main shank (col 0): full height
            tailComplex.setOccupied(0, r, 0, true)
            tailComplex.setOccupied(0, r, 1, true)
        }
        if (hasBridge) {
            // Tolerance shoulder bridge (col 1) + tapered dovetail (col 2) in upper layer only
            tailComplex.setOccupied(1, 1, 1, true)
            tailComplex.setOccupied(2, 1, 1, true)
        } else {
            tailComplex.setOccupied(1, 1, 1, true)
        }

        val explodeDist = w * 1.45f
        val parts = listOf(
            MortisePart(
                id = "socket_board",
                displayNameZh = "黑胡桃·燕尾卯板",
                roleZh = "斜壁暗底卯口",
                species = WoodSpecies.BLACK_WALNUT,
                grainAxis = GrainAxis.Y,
                explodeDirection = Vec3f(0f, 0f, -1f),
                explodeDistanceMm = explodeDist * 0.45f,
                mesh = sockComplex.buildMesh(GrainAxis.Y),
                colliders = sockComplex.buildColliders(),
            ),
            MortisePart(
                id = "tail_board",
                displayNameZh = "花梨木·燕尾榫板",
                roleZh = "梯形自锁榫头",
                species = WoodSpecies.ROSEWOOD,
                grainAxis = GrainAxis.X,
                explodeDirection = Vec3f(0f, 0f, 1f),
                explodeDistanceMm = explodeDist,
                mesh = tailComplex.buildMesh(GrainAxis.X),
                colliders = tailComplex.buildColliders(),
            ),
        )
        return BuiltJoint(
            parts = parts,
            effectiveDovetailAngleDeg = effectiveAngleDeg,
            minWallThicknessMm = minWallThicknessMm,
        )
    }

    /**
     * 3. Cross Half-Lap Joint (十字穿榫)
     * Two orthogonal flush-mating timbers notched at mid-span.
     * Unique pull axis for upper beam: +Y.
     */
    private fun buildCrossHalfLap(params: JointParams): BuiltJoint {
        val w = params.beamWidthMm
        val halfW = w * 0.5f
        val halfLen = w * 1.65f
        val tol = params.toleranceMm
        val halfTol = tol * 0.5f

        val shiftY = ((params.tenonLengthRatio - 0.85f) * 0.30f).coerceIn(-0.12f, 0.12f) * w
        val lowerSplitY = shiftY - halfTol
        val upperSplitY = shiftY + halfTol

        // Lower beam along X, notched on top center
        val lowerXs = floatArrayOf(-halfLen, -halfW - tol, halfW + tol, halfLen)
        val lowerYs = floatArrayOf(-halfW, lowerSplitY, halfW)
        val lowerZs = floatArrayOf(-halfW, halfW)
        val lowerGrid = RectGridPart(lowerXs, lowerYs, lowerZs)
        for (ix in 0 until lowerGrid.nx) {
            for (iy in 0 until lowerGrid.ny) {
                if (!(ix == 1 && iy == 1)) {
                    lowerGrid.set(ix, iy, 0, true)
                }
            }
        }

        // Upper beam along Z, notched on bottom center
        val upperXs = floatArrayOf(-halfW, halfW)
        val upperYs = floatArrayOf(-halfW, upperSplitY, halfW)
        val upperZs = floatArrayOf(-halfLen, -halfW - tol, halfW + tol, halfLen)
        val upperGrid = RectGridPart(upperXs, upperYs, upperZs)
        for (iy in 0 until upperGrid.ny) {
            for (iz in 0 until upperGrid.nz) {
                if (!(iz == 1 && iy == 0)) {
                    upperGrid.set(0, iy, iz, true)
                }
            }
        }

        val minWall = minOf(lowerSplitY + halfW, halfW - upperSplitY).coerceAtLeast(1.0f)
        val explodeDist = w * 1.35f
        val parts = listOf(
            MortisePart(
                id = "lower_beam",
                displayNameZh = "黑胡桃·下横梁",
                roleZh = "上开半槽承托梁",
                species = WoodSpecies.BLACK_WALNUT,
                grainAxis = GrainAxis.X,
                explodeDirection = Vec3f(0f, -1f, 0f),
                explodeDistanceMm = explodeDist * 0.55f,
                mesh = lowerGrid.buildMesh(GrainAxis.X),
                colliders = lowerGrid.buildMergedColliders(),
            ),
            MortisePart(
                id = "upper_beam",
                displayNameZh = "枫木·上纵梁",
                roleZh = "下开半槽交叠梁",
                species = WoodSpecies.MAPLE,
                grainAxis = GrainAxis.Z,
                explodeDirection = Vec3f(0f, 1f, 0f),
                explodeDistanceMm = explodeDist,
                mesh = upperGrid.buildMesh(GrainAxis.Z),
                colliders = upperGrid.buildMergedColliders(),
            ),
        )
        return BuiltJoint(
            parts = parts,
            effectiveDovetailAngleDeg = params.dovetailAngleDeg,
            minWallThicknessMm = minWall,
        )
    }

    /**
     * 4. Three-Way Zongjiao Corner Joint (三通粽角榫)
     * 3 orthogonal members meeting at a seamless cube corner [0, W]^3:
     *   - Part 1 (A): Black Walnut vertical leg extending along -Y
     *   - Part 2 (B): Rosewood horizontal X-rail extending along +X
     *   - Part 3 (C): Brushed Brass locking Z-rail extending along +Z
     *
     * Verified strict 3-step sequential interlock:
     *   Step 1: ONLY C (+Z) can pull out; A and B have 0 legal pull axes.
     *   Step 2: Once C is removed, B (+X) unlocks cleanly.
     *   Step 3: A remains.
     * Zero pinch edges even at toleranceMm = 0.0mm.
     */
    private fun buildZongjiaoCorner(params: JointParams): BuiltJoint {
        val w = params.beamWidthMm
        val tol = params.toleranceMm
        val armLen = w * (1.45f + 0.65f * ((params.tenonLengthRatio - 0.45f) / 0.70f).coerceIn(0f, 1f))

        // Internal sub-step proportions respond slightly to dovetailAngleDeg for tactile live customization
        val stepBias = ((params.dovetailAngleDeg - 14f) / 10f).coerceIn(-1f, 1f) * 0.03f
        val s1 = w * (1f / 3f + stepBias)
        val s2 = w * (2f / 3f - stepBias)

        // Coarse grid: 4 intervals per axis
        // X: 0..2 inside corner [0, W], index 3 = +X arm for B
        // Y: index 0 = -Y arm for A, 1..3 inside corner [0, W]
        // Z: 0..2 inside corner [0, W], index 3 = +Z arm for C
        val coarseXs = floatArrayOf(0f, s1, s2, w, w + armLen)
        val coarseYs = floatArrayOf(-armLen, 0f, s1, s2, w)
        val coarseZs = floatArrayOf(0f, s1, s2, w, w + armLen)

        val ownerA = 1 // leg_y
        val ownerB = 2 // rail_x
        val ownerC = 3 // rail_z (key)

        // Corner table indexed by [ly (0..2)][lz (0..2)][lx (0..2)]
        // Verified: 0 pinch edges, 100% face-connected, A/B locked (0 axes) at start, C unique +Z.
        val cornerTable = arrayOf(
            // ly = 0 (bottom of corner)
            arrayOf(
                intArrayOf(ownerA, ownerA, ownerB), // lz = 0
                intArrayOf(ownerB, ownerB, ownerB), // lz = 1
                intArrayOf(ownerB, ownerB, ownerB), // lz = 2
            ),
            // ly = 1 (middle of corner)
            arrayOf(
                intArrayOf(ownerA, ownerA, ownerB), // lz = 0
                intArrayOf(ownerB, ownerC, ownerC), // lz = 1
                intArrayOf(ownerC, ownerC, ownerC), // lz = 2
            ),
            // ly = 2 (top of corner)
            arrayOf(
                intArrayOf(ownerA, ownerA, ownerB), // lz = 0
                intArrayOf(ownerA, ownerA, ownerA), // lz = 1
                intArrayOf(ownerC, ownerA, ownerC), // lz = 2
            ),
        )

        fun ownerAt(ix: Int, iy: Int, iz: Int): Int {
            // Corner cube: ix in 0..2, iy in 1..3, iz in 0..2
            if (ix in 0..2 && iy in 1..3 && iz in 0..2) {
                return cornerTable[iy - 1][iz][ix]
            }
            // A's -Y vertical arm: ix in 0..2, iy == 0, iz in 0..2
            if (ix in 0..2 && iy == 0 && iz in 0..2) return ownerA
            // B's +X horizontal arm: ix == 3, iy in 1..3, iz in 0..2
            if (ix == 3 && iy in 1..3 && iz in 0..2) return ownerB
            // C's +Z horizontal key arm: ix in 0..2, iy in 1..3, iz == 3
            if (ix in 0..2 && iy in 1..3 && iz == 3) return ownerC
            return 0
        }

        val gridA = ToleranceVoxelGridBuilder.buildPartGrid(coarseXs, coarseYs, coarseZs, ::ownerAt, ownerA, tol)
        val gridB = ToleranceVoxelGridBuilder.buildPartGrid(coarseXs, coarseYs, coarseZs, ::ownerAt, ownerB, tol)
        val gridC = ToleranceVoxelGridBuilder.buildPartGrid(coarseXs, coarseYs, coarseZs, ::ownerAt, ownerC, tol)

        val minWall = (minOf(s1, s2 - s1, w - s2) - tol).coerceAtLeast(1.0f)
        val explodeDist = w * 1.45f
        val parts = listOf(
            MortisePart(
                id = "leg_y",
                displayNameZh = "黑胡桃·角立柱",
                roleZh = "垂向承重柱（三步解锁）",
                species = WoodSpecies.BLACK_WALNUT,
                grainAxis = GrainAxis.Y,
                explodeDirection = Vec3f(0f, -1f, 0f),
                explodeDistanceMm = explodeDist * 0.85f,
                mesh = gridA.buildMesh(GrainAxis.Y),
                colliders = gridA.buildMergedColliders(),
            ),
            MortisePart(
                id = "rail_x",
                displayNameZh = "花梨木·横枨",
                roleZh = "次锁构件（二步抽出）",
                species = WoodSpecies.ROSEWOOD,
                grainAxis = GrainAxis.X,
                explodeDirection = Vec3f(1f, 0f, 0f),
                explodeDistanceMm = explodeDist,
                mesh = gridB.buildMesh(GrainAxis.X),
                colliders = gridB.buildMergedColliders(),
            ),
            MortisePart(
                id = "rail_z",
                displayNameZh = "拉丝黄铜·主锁纵枨",
                roleZh = "唯一钥匙件（先沿 +Z 抽出）",
                species = WoodSpecies.BRUSHED_BRASS,
                grainAxis = GrainAxis.Z,
                explodeDirection = Vec3f(0f, 0f, 1f),
                explodeDistanceMm = explodeDist * 1.15f,
                mesh = gridC.buildMesh(GrainAxis.Z),
                colliders = gridC.buildMergedColliders(),
            ),
        )
        return BuiltJoint(
            parts = parts,
            effectiveDovetailAngleDeg = params.dovetailAngleDeg,
            minWallThicknessMm = minWall,
        )
    }

    /**
     * 5. Six-Piece Luban Burr Lock (六柱鲁班锁)
     * Authentic 3-axis orthogonal 6-bar burr built on a 6x6x6 coarse coordinate space
     * (4x4x4 interlocking core indices 1..4, plus outer overhang indices 0 and 5).
     *
     * Verified multi-step cascade unlock:
     *   Step 1: ONLY `key_x0` (Brushed Brass solid key bar) can pull out (±X). All 5 wooden bars have 0 legal axes!
     *   Step 2: ONLY `pillar_y0` unlocks (±Y).
     *   Step 3: ONLY `pillar_x1` unlocks (-Z).
     *   Step 4-5: `pillar_z0` & `pillar_z1` unlock, leaving `pillar_y1`.
     */
    private fun buildLubanLock6(params: JointParams): BuiltJoint {
        val barWidth = params.beamWidthMm * 0.68f
        val unit = barWidth * 0.5f
        val tol = params.toleranceMm
        val normRatio = ((params.tenonLengthRatio - JointParams.MIN_TENON_RATIO) /
            (JointParams.MAX_TENON_RATIO - JointParams.MIN_TENON_RATIO)).coerceIn(0f, 1f)
        val overhang = unit * (1.45f + 1.15f * normRatio)

        // Coarse indices 0..5 along each axis:
        //   0 = negative overhang [-overhang, 0]
        //   1..4 = central 4x4x4 interlocking core (each step = unit)
        //   5 = positive overhang [4*unit, 4*unit + overhang]
        val coarse = floatArrayOf(
            -overhang,
            0f,
            unit,
            unit * 2f,
            unit * 3f,
            unit * 4f,
            unit * 4f + overhang,
        )

        // Helper mapping coarse grid coordinates (ix, iy, iz) in 0..5 to core coordinates (cx, cy, cz) in -1..4
        // where core {0,1,2,3} corresponds to coarse {1,2,3,4}, negative overhang -> -1, positive overhang -> 4.
        val idKeyX0 = 1
        val idPillarX1 = 2
        val idPillarY0 = 3
        val idPillarY1 = 4
        val idPillarZ0 = 5
        val idPillarZ1 = 6

        fun ownerAt(ix: Int, iy: Int, iz: Int): Int {
            val cx = ix - 1 // -1..4
            val cy = iy - 1
            val cz = iz - 1

            // 1. Key Bar X0 (un-notched solid brass bar): cx in -1..4, cy in 0..1, cz in 1..2
            if (cy in 0..1 && cz in 1..2) {
                return idKeyX0
            }

            // 2. Pillar X1 (top X bar): cx in -1..4, cy in 2..3, cz in 1..2
            //    Cut y=2 for cx in 0..3 (for Z0/Z1), AND cut (cy=3, cz=1) for cx in 1..2 (to unlock Y0 in step 2)
            if (cy in 2..3 && cz in 1..2) {
                val cutInnerY = cy == 2 && cx in 0..3
                val cutTopSlot = cy == 3 && cz == 1 && cx in 1..2
                if (!cutInnerY && !cutTopSlot) return idPillarX1
            }

            // 3. Pillar Y0 (back Y bar): cy in -1..4, cx in 1..2, cz in 0..1
            //    Outer spine cz=0 solid; inner cz=1 cut for cy in 0..3
            if (cx in 1..2 && cz in 0..1) {
                if (cz == 0 || cy !in 0..3) return idPillarY0
            }

            // 4. Pillar Y1 (front Y bar): cy in -1..4, cx in 1..2, cz in 2..3
            //    Outer spine cz=3 solid; inner cz=2 cut for cy in 0..3
            if (cx in 1..2 && cz in 2..3) {
                if (cz == 3 || cy !in 0..3) return idPillarY1
            }

            // 5. Pillar Z0 (left Z bar): cz in -1..4, cx in 0..1, cy in 1..2
            //    Cut cy=1 for cz in 1..2 (for Key X0); cut cx=1 at cz in {0, 3} (for Y0/Y1) and (cx=1, cy=2, cz=1)
            if (cx in 0..1 && cy in 1..2) {
                val inX0 = cy == 1 && cz in 1..2
                val inYEnds = cx == 1 && (cz == 0 || cz == 3)
                val openZ1Tooth = cx == 1 && cy == 2 && cz == 1
                if (!inX0 && !inYEnds && !openZ1Tooth) return idPillarZ0
            }

            // 6. Pillar Z1 (right Z bar, mirror of Z0): cz in -1..4, cx in 2..3, cy in 1..2
            if (cx in 2..3 && cy in 1..2) {
                val inX0 = cy == 1 && cz in 1..2
                val inYEnds = cx == 2 && (cz == 0 || cz == 3)
                val openZ1Tooth = cx == 2 && cy == 2 && cz == 1
                if (!inX0 && !inYEnds && !openZ1Tooth) return idPillarZ1
            }

            return 0
        }

        val explodeDist = barWidth * 1.95f

        data class Spec(
            val owner: Int,
            val id: String,
            val nameZh: String,
            val roleZh: String,
            val species: WoodSpecies,
            val grain: GrainAxis,
            val explodeDir: Vec3f,
            val explodeScale: Float,
        )

        val specs = listOf(
            Spec(idKeyX0, "key_x0", "拉丝黄铜·主锁芯", "唯一无槽钥匙柱（先沿 ±X 抽出）", WoodSpecies.BRUSHED_BRASS, GrainAxis.X, Vec3f(1f, 0f, 0f), 1.35f),
            Spec(idPillarY0, "pillar_y0", "黑胡桃·后立柱", "二步解锁柱（沿 ±Y 抽出）", WoodSpecies.BLACK_WALNUT, GrainAxis.Y, Vec3f(0f, 1f, -0.55f).normalized(), 1.10f),
            Spec(idPillarX1, "pillar_x1", "黑胡桃·上横柱", "三步解锁柱（沿 -Z 抽出）", WoodSpecies.BLACK_WALNUT, GrainAxis.X, Vec3f(0f, 0.55f, -1f).normalized(), 1.05f),
            Spec(idPillarZ0, "pillar_z0", "花梨木·左纵柱", "四步解锁柱（沿 -X/+Y 抽出）", WoodSpecies.ROSEWOOD, GrainAxis.Z, Vec3f(-1f, 0.25f, 0f).normalized(), 1.0f),
            Spec(idPillarZ1, "pillar_z1", "枫木·右纵柱", "五步解锁柱（沿 +X/+Y 抽出）", WoodSpecies.MAPLE, GrainAxis.Z, Vec3f(1f, 0.25f, 0f).normalized(), 1.0f),
            Spec(idPillarY1, "pillar_y1", "花梨木·前立柱", "末位母柱（稳固基准）", WoodSpecies.ROSEWOOD, GrainAxis.Y, Vec3f(0f, -0.35f, 1f).normalized(), 0.90f),
        )

        val parts = specs.map { spec ->
            val grid = ToleranceVoxelGridBuilder.buildPartGrid(coarse, coarse, coarse, ::ownerAt, spec.owner, tol)
            MortisePart(
                id = spec.id,
                displayNameZh = spec.nameZh,
                roleZh = spec.roleZh,
                species = spec.species,
                grainAxis = spec.grain,
                explodeDirection = spec.explodeDir,
                explodeDistanceMm = explodeDist * spec.explodeScale,
                mesh = grid.buildMesh(spec.grain),
                colliders = grid.buildMergedColliders(),
            )
        }
        return BuiltJoint(
            parts = parts,
            effectiveDovetailAngleDeg = params.dovetailAngleDeg,
            minWallThicknessMm = (unit - tol).coerceAtLeast(1.0f),
        )
    }

    /**
     * 6. Pinned Keyed Scarf Joint (楔钉榫)
     * Black Walnut left beam with enclosed eyelet tenon + Rosewood right beam with full mortise
     * housing + Brushed Brass transverse locking pin piercing through both along Z.
     * Step 1: ONLY `brass_wedge` pulls along ±Z (both timber beams have 0 legal axes!).
     * Step 2: Once `brass_wedge` leaves, `left_beam` unlocks uniquely along -X (and `right_beam` +X).
     */
    private fun buildWedgedScarf(params: JointParams): BuiltJoint {
        val w = params.beamWidthMm
        val halfW = w * 0.5f
        val tol = params.toleranceMm

        val lapHalf = w * (0.68f + 0.42f * ((params.tenonLengthRatio - 0.45f) / 0.70f).coerceIn(0f, 1f))
        val pinHalf = (w * 0.16f).coerceAtLeast(3.2f)
        val armEnd = lapHalf + w * 1.25f
        val pinExt = w * 0.24f

        // 5 X intervals: [left shank, tenon left cheek, pin column, tenon right cheek, right shank]
        val coarseXs = floatArrayOf(-armEnd, -lapHalf, -pinHalf, pinHalf, lapHalf, armEnd)
        // 5 Y intervals: [bottom housing wall, tenon lower cheek, pin eye, tenon upper cheek, top housing wall]
        val yWall = halfW * 0.58f
        val yPin = halfW * 0.22f
        val coarseYs = floatArrayOf(-halfW, -yWall, -yPin, yPin, yWall, halfW)
        // 5 Z intervals: [back proud pin, back housing wall, center tenon, front housing wall, front proud pin]
        val zTenon = halfW * 0.36f
        val coarseZs = floatArrayOf(-halfW - pinExt, -halfW, -zTenon, zTenon, halfW, halfW + pinExt)

        val ownerLeft = 1
        val ownerRight = 2
        val ownerPin = 3

        fun ownerAt(ix: Int, iy: Int, iz: Int): Int {
            // Brass transverse locking pin: ix == 2, iy == 2, all iz in 0..4
            if (ix == 2 && iy == 2 && iz in 0..4) return ownerPin

            // Timber occupies iz in 1..3
            if (iz !in 1..3) return 0

            // Left solid shank (ix == 0)
            if (ix == 0) return ownerLeft
            // Right solid shank (ix == 4)
            if (ix == 4) return ownerRight

            // Central scarf zone (ix in 1..3)
            if (iz == 2) {
                // Center slice: A's tenon occupies iy in 1..3 (except pin eye at ix==2, iy==2); B wraps top/bottom
                return if (iy in 1..3) ownerLeft else ownerRight
            }
            // Front & back housing cheeks (iz == 1 or iz == 3): owned by B (with pin eye cut at ix==2, iy==2)
            return ownerRight
        }

        val gridLeft = ToleranceVoxelGridBuilder.buildPartGrid(coarseXs, coarseYs, coarseZs, ::ownerAt, ownerLeft, tol)
        val gridRight = ToleranceVoxelGridBuilder.buildPartGrid(coarseXs, coarseYs, coarseZs, ::ownerAt, ownerRight, tol)
        val gridPin = ToleranceVoxelGridBuilder.buildPartGrid(coarseXs, coarseYs, coarseZs, ::ownerAt, ownerPin, tol)

        val minWall = (minOf(halfW - zTenon, halfW - yWall, yWall - yPin) - tol).coerceAtLeast(1.0f)
        val explodeDist = w * 1.45f
        val parts = listOf(
            MortisePart(
                id = "left_beam",
                displayNameZh = "黑胡桃·左榫梁",
                roleZh = "穿眼暗榫梁（拔销后沿 -X 拉开）",
                species = WoodSpecies.BLACK_WALNUT,
                grainAxis = GrainAxis.X,
                explodeDirection = Vec3f(-1f, 0f, 0f),
                explodeDistanceMm = explodeDist,
                mesh = gridLeft.buildMesh(GrainAxis.X),
                colliders = gridLeft.buildMergedColliders(),
            ),
            MortisePart(
                id = "right_beam",
                displayNameZh = "花梨木·右卯梁",
                roleZh = "包槽暗卯梁（拔销后沿 +X 拉开）",
                species = WoodSpecies.ROSEWOOD,
                grainAxis = GrainAxis.X,
                explodeDirection = Vec3f(1f, 0f, 0f),
                explodeDistanceMm = explodeDist,
                mesh = gridRight.buildMesh(GrainAxis.X),
                colliders = gridRight.buildMergedColliders(),
            ),
            MortisePart(
                id = "brass_wedge",
                displayNameZh = "拉丝黄铜·楔钉销",
                roleZh = "唯一锁销（先沿 ±Z 抽出）",
                species = WoodSpecies.BRUSHED_BRASS,
                grainAxis = GrainAxis.Z,
                explodeDirection = Vec3f(0f, 0f, 1f),
                explodeDistanceMm = explodeDist * 1.15f,
                mesh = gridPin.buildMesh(GrainAxis.Z),
                colliders = gridPin.buildMergedColliders(),
            ),
        )
        return BuiltJoint(
            parts = parts,
            effectiveDovetailAngleDeg = params.dovetailAngleDeg,
            minWallThicknessMm = minWall,
        )
    }

    /**
     * 7. Song-Dynasty Miniature Dougong Node (宋式微缩斗拱 · 一斗三升)
     * 5 architectural components stacked & cross-locked:
     *   - `zuodou` (Black Walnut main bearing block with cruciform cradle)
     *   - `nidaogong` (Rosewood transverse X-bracket arm, locked in all 6 axes at start!)
     *   - `huagong` (Maple cantilevered Z-bracket arm bridging over nidaogong, unique +Y lift)
     *   - `sandou_l` & `sandou_r` (Brushed Brass left/right wing bearing blocks capping nidaogong pegs)
     */
    private fun buildSongDougong(params: JointParams): BuiltJoint {
        val unit = params.beamWidthMm * 0.56f
        val tol = params.toleranceMm
        val wingStretch = 0.88f + 0.34f * ((params.tenonLengthRatio - 0.45f) / 0.70f).coerceIn(0f, 1f)
        val wingU = unit * wingStretch

        // 7 X intervals: [left tip, left wing, cradle L, center, cradle R, right wing, right tip]
        val coarseXs = floatArrayOf(
            -unit * 1.5f - wingU * 2f,
            -unit * 1.5f - wingU,
            -unit * 1.5f,
            -unit * 0.5f,
            unit * 0.5f,
            unit * 1.5f,
            unit * 1.5f + wingU,
            unit * 1.5f + wingU * 2f,
        )
        // 7 Y intervals:
        //   0: zuodou solid bottom floor (斗底)
        //   1: zuodou pedestal walls + nidaogong center blind mortise peg (斗心暗榫)
        //   2: zuodou 4 corner cradle ears + nidaogong lower spine + huagong cradle feet
        //   3: nidaogong upper wings + huagong cantilevered bridge
        //   4: nidaogong wing-tip pegs + huagong upturned crowns + sandou lower locating cheeks
        //   5: sandou solid bearing seats (散斗斗底)
        //   6: sandou upward-opening (+Y) U-shaped dou ears (散斗斗耳)
        val coarseYs = floatArrayOf(
            0f,
            unit * 0.55f,
            unit * 1.15f,
            unit * 2.05f,
            unit * 2.95f,
            unit * 3.70f,
            unit * 4.45f,
            unit * 5.15f,
        )
        // 5 Z intervals: [back overhang, cradle back, center, cradle front, front overhang]
        val coarseZs = floatArrayOf(
            -unit * 1.5f - wingU,
            -unit * 1.5f,
            -unit * 0.5f,
            unit * 0.5f,
            unit * 1.5f,
            unit * 1.5f + wingU,
        )

        val ownerZuodou = 1
        val ownerNidao = 2
        val ownerHua = 3
        val ownerSandouL = 4
        val ownerSandouR = 5

        fun ownerAt(ix: Int, iy: Int, iz: Int): Int {
            // 1. Zuodou (坐斗): solid 3x3 bottom floor (iy=0) + 3x3 ring around center blind socket (iy=1)
            //    + 4 corner cradle ears (iy=2)
            if (iy == 0 && ix in 2..4 && iz in 1..3) return ownerZuodou
            if (iy == 1 && ix in 2..4 && iz in 1..3 && !(ix == 3 && iz == 2)) return ownerZuodou
            if (iy == 2 && (ix == 2 || ix == 4) && (iz == 1 || iz == 3)) return ownerZuodou

            // 2. Nidaogong (泥道拱): center blind mortise peg (3,1,2) + lower X-bracket + full wings + wing-tip pegs
            if (iz == 2) {
                if (iy == 1 && ix == 3) return ownerNidao
                if (iy == 2 && ix in 1..5) return ownerNidao
                if (iy == 3 && ix in 0..6 && ix != 3) return ownerNidao
                if (iy == 4 && (ix == 0 || ix == 6)) return ownerNidao
            }

            // 3. Huagong (华拱): cantilevered Z-bracket with cradle feet + bridge over nidaogong + upturned tips
            if (ix == 3) {
                if (iy == 2 && (iz == 1 || iz == 3)) return ownerHua
                if (iy == 3 && iz in 0..4) return ownerHua
                if (iy == 4 && (iz == 0 || iz == 2 || iz == 4)) return ownerHua
            }

            // 4. Left Sandou (左散斗): upright +Y open U-shaped bearing block (ears iy=6, seat iy=5,
            //    lower locating cheeks iy=4 clamping left wing peg (0, 4, 2))
            if (ix == 0 && iz in 1..3) {
                if (iy == 4 && (iz == 1 || iz == 3)) return ownerSandouL
                if (iy == 5) return ownerSandouL
                if (iy == 6 && (iz == 1 || iz == 3)) return ownerSandouL
            }

            // 5. Right Sandou (右散斗): symmetrical upright +Y open U-shaped bearing block capping (6, 4, 2)
            if (ix == 6 && iz in 1..3) {
                if (iy == 4 && (iz == 1 || iz == 3)) return ownerSandouR
                if (iy == 5) return ownerSandouR
                if (iy == 6 && (iz == 1 || iz == 3)) return ownerSandouR
            }

            return 0
        }

        val explodeDist = unit * 2.35f
        val gZuodou = ToleranceVoxelGridBuilder.buildPartGrid(coarseXs, coarseYs, coarseZs, ::ownerAt, ownerZuodou, tol)
        val gNidao = ToleranceVoxelGridBuilder.buildPartGrid(coarseXs, coarseYs, coarseZs, ::ownerAt, ownerNidao, tol)
        val gHua = ToleranceVoxelGridBuilder.buildPartGrid(coarseXs, coarseYs, coarseZs, ::ownerAt, ownerHua, tol)
        val gSandouL = ToleranceVoxelGridBuilder.buildPartGrid(coarseXs, coarseYs, coarseZs, ::ownerAt, ownerSandouL, tol)
        val gSandouR = ToleranceVoxelGridBuilder.buildPartGrid(coarseXs, coarseYs, coarseZs, ::ownerAt, ownerSandouR, tol)

        val parts = listOf(
            MortisePart(
                id = "zuodou",
                displayNameZh = "黑胡桃·坐斗",
                roleZh = "十字斗口承重底座",
                species = WoodSpecies.BLACK_WALNUT,
                grainAxis = GrainAxis.X,
                explodeDirection = Vec3f(0f, -1f, 0f),
                explodeDistanceMm = explodeDist * 0.70f,
                mesh = gZuodou.buildMesh(GrainAxis.X),
                colliders = gZuodou.buildMergedColliders(),
            ),
            MortisePart(
                id = "nidaogong",
                displayNameZh = "花梨木·泥道拱",
                roleZh = "横置主拱（须先卸华拱与散斗）",
                species = WoodSpecies.ROSEWOOD,
                grainAxis = GrainAxis.X,
                explodeDirection = Vec3f(0f, 0.25f, 0f).normalized(),
                explodeDistanceMm = explodeDist * 0.30f,
                mesh = gNidao.buildMesh(GrainAxis.X),
                colliders = gNidao.buildMergedColliders(),
            ),
            MortisePart(
                id = "huagong",
                displayNameZh = "枫木·华拱",
                roleZh = "出挑纵拱（沿 +Y 向上卸出）",
                species = WoodSpecies.MAPLE,
                grainAxis = GrainAxis.Z,
                explodeDirection = Vec3f(0f, 1f, 0f),
                explodeDistanceMm = explodeDist * 0.95f,
                mesh = gHua.buildMesh(GrainAxis.Z),
                colliders = gHua.buildMergedColliders(),
            ),
            MortisePart(
                id = "sandou_l",
                displayNameZh = "拉丝黄铜·左散斗",
                roleZh = "左翼正置承斗（沿 +Y 向上卸出）",
                species = WoodSpecies.BRUSHED_BRASS,
                grainAxis = GrainAxis.Z,
                explodeDirection = Vec3f(-0.45f, 1f, 0f).normalized(),
                explodeDistanceMm = explodeDist * 1.15f,
                mesh = gSandouL.buildMesh(GrainAxis.Z),
                colliders = gSandouL.buildMergedColliders(),
            ),
            MortisePart(
                id = "sandou_r",
                displayNameZh = "拉丝黄铜·右散斗",
                roleZh = "右翼正置承斗（沿 +Y 向上卸出）",
                species = WoodSpecies.BRUSHED_BRASS,
                grainAxis = GrainAxis.Z,
                explodeDirection = Vec3f(0.45f, 1f, 0f).normalized(),
                explodeDistanceMm = explodeDist * 1.15f,
                mesh = gSandouR.buildMesh(GrainAxis.Z),
                colliders = gSandouR.buildMergedColliders(),
            ),
        )
        return BuiltJoint(
            parts = parts,
            effectiveDovetailAngleDeg = params.dovetailAngleDeg,
            minWallThicknessMm = (unit * 0.55f - tol).coerceAtLeast(1.0f),
        )
    }
}
