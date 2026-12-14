package com.bykite.mortisespace.mortisecore

/**
 * Public tolerance-aware voxel solid builder wrapping [ToleranceVoxelGridBuilder].
 * Enables external developers to author closed-manifold, SAT-compatible, sliceable,
 * and 3D-printable custom mortise-and-tenon joints in ~30 lines without touching internal APIs.
 */
class MortiseVoxelGrid(
    val coarseXs: FloatArray,
    val coarseYs: FloatArray,
    val coarseZs: FloatArray,
    val toleranceMm: Float = 0.20f,
    private val ownerAt: (ix: Int, iy: Int, iz: Int) -> Int,
    private val defaultOwner: Int = 1,
) {
    private fun partGrid(ownerId: Int): RectGridPart =
        ToleranceVoxelGridBuilder.buildPartGrid(
            coarseXs = coarseXs,
            coarseYs = coarseYs,
            coarseZs = coarseZs,
            ownerAt = ownerAt,
            targetOwner = ownerId,
            toleranceMm = toleranceMm,
        )

    fun buildMesh(grainAxis: GrainAxis = GrainAxis.X, ownerId: Int = defaultOwner): PartMesh =
        partGrid(ownerId).buildMesh(grainAxis)

    fun buildColliders(ownerId: Int = defaultOwner): List<ConvexPolyhedron> =
        partGrid(ownerId).buildMergedColliders()

    fun buildPartMeshAndColliders(
        ownerId: Int = defaultOwner,
        grainAxis: GrainAxis = GrainAxis.X,
    ): Pair<PartMesh, List<ConvexPolyhedron>> {
        val grid = partGrid(ownerId)
        return grid.buildMesh(grainAxis) to grid.buildMergedColliders()
    }

    fun buildPart(
        ownerId: Int,
        id: String,
        displayNameZh: String,
        roleZh: String,
        species: WoodSpecies,
        grainAxis: GrainAxis,
        explodeDirection: Vec3f,
        explodeDistanceMm: Float,
        isKeyPart: Boolean = (species == WoodSpecies.BRUSHED_BRASS),
    ): MortisePart {
        val grid = partGrid(ownerId)
        val normDir = explodeDirection.normalized()
        return MortisePart(
            id = id,
            displayNameZh = displayNameZh,
            roleZh = roleZh,
            species = species,
            grainAxis = grainAxis,
            explodeDirection = if (normDir.lengthSquared() > 1e-6f) normDir else Vec3f(0f, 1f, 0f),
            explodeDistanceMm = explodeDistanceMm,
            mesh = grid.buildMesh(grainAxis),
            colliders = grid.buildMergedColliders(),
            isKeyPart = isKeyPart,
        )
    }

    fun buildAssembly(
        parts: List<MortisePart>,
        type: JointType = JointType.STRAIGHT_TENON,
        params: JointParams = JointParams(toleranceMm = toleranceMm),
        centerAtOrigin: Boolean = true,
        minWallThicknessMm: Float = params.beamWidthMm * 0.16f,
    ): MortiseAssembly {
        require(parts.isNotEmpty()) { "Custom joint assembly must contain at least one part" }
        var bounds = parts.first().mesh.boundsMm
        for (i in 1 until parts.size) {
            bounds = bounds.union(parts[i].mesh.boundsMm)
        }
        val finalParts = if (centerAtOrigin) {
            val offset = -bounds.center
            bounds = bounds.translated(offset)
            parts.map { it.translated(offset) }
        } else {
            parts
        }
        return MortiseAssembly(
            type = type,
            params = params.validated(),
            parts = finalParts,
            boundsMm = bounds,
            minWallThicknessMm = minWallThicknessMm,
        )
    }

    companion object {
        fun build(
            coarseXs: FloatArray,
            coarseYs: FloatArray,
            coarseZs: FloatArray,
            toleranceMm: Float = 0.20f,
            ownerAt: (ix: Int, iy: Int, iz: Int) -> Int,
            targetOwner: Int = 1,
        ): MortiseVoxelGrid = MortiseVoxelGrid(
            coarseXs = coarseXs,
            coarseYs = coarseYs,
            coarseZs = coarseZs,
            toleranceMm = toleranceMm,
            ownerAt = ownerAt,
            defaultOwner = targetOwner,
        )
    }
}

fun mortiseGrid(
    coarseXs: FloatArray,
    coarseYs: FloatArray,
    coarseZs: FloatArray,
    toleranceMm: Float = 0.20f,
    ownerAt: (ix: Int, iy: Int, iz: Int) -> Int,
): MortiseVoxelGrid = MortiseVoxelGrid(
    coarseXs = coarseXs,
    coarseYs = coarseYs,
    coarseZs = coarseZs,
    toleranceMm = toleranceMm,
    ownerAt = ownerAt,
)

data class CustomJointDescriptor(
    val id: String,
    val displayNameZh: String,
    val displayNameEn: String,
    val eraTag: String,
    val craftNote: String,
    val builder: (JointParams) -> MortiseAssembly,
)

/**
 * Open registry pre-populated with all 7 built-in [JointType] structures and supporting
 * runtime registration of custom third-party parametric joints.
 */
object JointRegistry {

    private val builtInIds: Set<String> = JointType.entries.map { it.id }.toSet()
    private val descriptors = LinkedHashMap<String, CustomJointDescriptor>()

    init {
        for (type in JointType.entries) {
            descriptors[type.id] = CustomJointDescriptor(
                id = type.id,
                displayNameZh = type.displayNameZh,
                displayNameEn = type.displayNameEn,
                eraTag = type.eraTag,
                craftNote = type.craftNote,
                builder = { params -> MortiseJointFactory.generate(type, params) },
            )
        }
    }

    @Synchronized
    fun register(descriptor: CustomJointDescriptor): Boolean {
        if (descriptor.id.isBlank() || descriptor.id in builtInIds || descriptor.id in descriptors) {
            return false
        }
        descriptors[descriptor.id] = descriptor
        return true
    }

    @Synchronized
    fun unregister(id: String): Boolean {
        if (id in builtInIds) return false
        return descriptors.remove(id) != null
    }

    @Synchronized
    fun find(id: String): CustomJointDescriptor? = descriptors[id]

    @Synchronized
    fun allIds(): List<String> = descriptors.keys.toList()

    @Synchronized
    fun all(): List<CustomJointDescriptor> = descriptors.values.toList()

    fun generate(id: String, params: JointParams = JointParams()): MortiseAssembly? =
        find(id)?.builder?.invoke(params.validated())
}
