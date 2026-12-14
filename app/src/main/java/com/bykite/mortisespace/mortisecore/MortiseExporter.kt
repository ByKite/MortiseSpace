package com.bykite.mortisespace.mortisecore

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Pure-Kotlin multi-part STL (ASCII & Binary) and open `.mortise.json` blueprint exporter.
 * Outputs true millimeter coordinates ready for FDM/SLA 3D printing slicers.
 */
object MortiseExporter {

    const val BLUEPRINT_SCHEMA_VERSION = "mortise.v1"

    /**
     * Exports a single [MortisePart] to standard ASCII STL in millimeters.
     */
    fun exportPartAsciiStl(
        part: MortisePart,
        offsetMm: Vec3f = Vec3f.ZERO,
    ): String {
        val sb = StringBuilder(part.mesh.triangleCount * 160 + 64)
        val safeName = part.id.replace(Regex("[^A-Za-z0-9_-]"), "_")
        sb.append("solid ").append(safeName).append('\n')
        val pos = part.mesh.positions
        val idx = part.mesh.indices

        var t = 0
        while (t < idx.size) {
            val i0 = idx[t] * 3
            val i1 = idx[t + 1] * 3
            val i2 = idx[t + 2] * 3
            t += 3

            val p0 = Vec3f(pos[i0] + offsetMm.x, pos[i0 + 1] + offsetMm.y, pos[i0 + 2] + offsetMm.z)
            val p1 = Vec3f(pos[i1] + offsetMm.x, pos[i1 + 1] + offsetMm.y, pos[i1 + 2] + offsetMm.z)
            val p2 = Vec3f(pos[i2] + offsetMm.x, pos[i2 + 1] + offsetMm.y, pos[i2 + 2] + offsetMm.z)
            val n = (p1 - p0).cross(p2 - p0).normalized()

            sb.append("  facet normal ")
                .append(f6(n.x)).append(' ').append(f6(n.y)).append(' ').append(f6(n.z)).append('\n')
            sb.append("    outer loop\n")
            sb.append("      vertex ").append(f4(p0.x)).append(' ').append(f4(p0.y)).append(' ').append(f4(p0.z)).append('\n')
            sb.append("      vertex ").append(f4(p1.x)).append(' ').append(f4(p1.y)).append(' ').append(f4(p1.z)).append('\n')
            sb.append("      vertex ").append(f4(p2.x)).append(' ').append(f4(p2.y)).append(' ').append(f4(p2.z)).append('\n')
            sb.append("    endloop\n")
            sb.append("  endfacet\n")
        }
        sb.append("endsolid ").append(safeName).append('\n')
        return sb.toString()
    }

    /**
     * Exports a single [MortisePart] to compact little-endian Binary STL (80-byte header + uint32 count + 50B/facet).
     */
    fun exportPartBinaryStl(
        part: MortisePart,
        offsetMm: Vec3f = Vec3f.ZERO,
    ): ByteArray {
        val triCount = part.mesh.triangleCount
        val buffer = ByteBuffer.allocate(84 + triCount * 50).order(ByteOrder.LITTLE_ENDIAN)
        val headerText = "MortiseSpace STL mm | ${part.id}".encodeToByteArray()
        for (i in 0 until 80) {
            buffer.put(if (i < headerText.size) headerText[i] else 0.toByte())
        }
        buffer.putInt(triCount)

        val pos = part.mesh.positions
        val idx = part.mesh.indices
        var t = 0
        while (t < idx.size) {
            val i0 = idx[t] * 3
            val i1 = idx[t + 1] * 3
            val i2 = idx[t + 2] * 3
            t += 3

            val p0 = Vec3f(pos[i0] + offsetMm.x, pos[i0 + 1] + offsetMm.y, pos[i0 + 2] + offsetMm.z)
            val p1 = Vec3f(pos[i1] + offsetMm.x, pos[i1 + 1] + offsetMm.y, pos[i1 + 2] + offsetMm.z)
            val p2 = Vec3f(pos[i2] + offsetMm.x, pos[i2 + 1] + offsetMm.y, pos[i2 + 2] + offsetMm.z)
            val n = (p1 - p0).cross(p2 - p0).normalized()

            buffer.putFloat(n.x); buffer.putFloat(n.y); buffer.putFloat(n.z)
            buffer.putFloat(p0.x); buffer.putFloat(p0.y); buffer.putFloat(p0.z)
            buffer.putFloat(p1.x); buffer.putFloat(p1.y); buffer.putFloat(p1.z)
            buffer.putFloat(p2.x); buffer.putFloat(p2.y); buffer.putFloat(p2.z)
            buffer.putShort(0)
        }
        return buffer.array()
    }

    /**
     * Exports every part in [assembly] as its own individual STL file map (`<joint>_<partId>.stl` -> ASCII STL).
     */
    fun exportAssemblyMultiPartAsciiStl(assembly: MortiseAssembly): Map<String, String> {
        val result = LinkedHashMap<String, String>(assembly.parts.size)
        for (part in assembly.parts) {
            val filename = "${assembly.type.id}_${part.id}.stl"
            result[filename] = exportPartAsciiStl(part)
        }
        return result
    }

    /**
     * Exports an open, self-describing `.mortise.json` parametric blueprint containing parameters,
     * disassembly solve sequence, educational mechanics summary, and part bounds/triangle metadata.
     */
    fun exportBlueprintJson(
        assembly: MortiseAssembly,
        evaluation: MechanicsEvaluation = MechanicsEvaluator.evaluate(assembly),
        solveSteps: List<SolveStep>? = InterferenceEngine.solveDisassembly(assembly),
    ): String {
        val p = assembly.params
        val sb = StringBuilder(2048)
        sb.append("{\n")
        sb.append("  \"schema\": \"").append(BLUEPRINT_SCHEMA_VERSION).append("\",\n")
        sb.append("  \"generator\": \"MortiseSpace mortisecore\",\n")
        sb.append("  \"units\": \"mm\",\n")
        sb.append("  \"jointType\": \"").append(assembly.type.id).append("\",\n")
        sb.append("  \"displayNameZh\": \"").append(escapeJson(assembly.type.displayNameZh)).append("\",\n")
        sb.append("  \"displayNameEn\": \"").append(escapeJson(assembly.type.displayNameEn)).append("\",\n")
        sb.append("  \"params\": {\n")
        sb.append("    \"beamWidthMm\": ").append(f3(p.beamWidthMm)).append(",\n")
        sb.append("    \"tenonLengthRatio\": ").append(f3(p.tenonLengthRatio)).append(",\n")
        sb.append("    \"dovetailAngleDeg\": ").append(f3(p.dovetailAngleDeg)).append(",\n")
        sb.append("    \"effectiveDovetailAngleDeg\": ").append(f3(assembly.effectiveDovetailAngleDeg)).append(",\n")
        sb.append("    \"toleranceMm\": ").append(f3(p.toleranceMm)).append("\n")
        sb.append("  },\n")
        sb.append("  \"mechanicsEvaluation\": {\n")
        sb.append("    \"modelTag\": \"").append(escapeJson(evaluation.modelTag)).append("\",\n")
        sb.append("    \"disclaimerZh\": \"").append(escapeJson(evaluation.disclaimerZh)).append("\",\n")
        sb.append("    \"nominalSectionAreaMm2\": ").append(f2(evaluation.nominalSectionAreaMm2)).append(",\n")
        sb.append("    \"criticalNeckAreaMm2\": ").append(f2(evaluation.criticalNeckAreaMm2)).append(",\n")
        sb.append("    \"bearingAreaMm2\": ").append(f2(evaluation.bearingAreaMm2)).append(",\n")
        sb.append("    \"shearSectionRatio\": ").append(f3(evaluation.shearSectionRatio)).append(",\n")
        sb.append("    \"tensileRetentionScore\": ").append(f3(evaluation.tensileRetentionScore)).append(",\n")
        sb.append("    \"fitQualityZh\": \"").append(escapeJson(evaluation.fitQualityZh)).append("\"\n")
        sb.append("  },\n")
        sb.append("  \"parts\": [\n")
        assembly.parts.forEachIndexed { i, part ->
            val b = part.mesh.boundsMm
            sb.append("    {\n")
            sb.append("      \"id\": \"").append(escapeJson(part.id)).append("\",\n")
            sb.append("      \"displayNameZh\": \"").append(escapeJson(part.displayNameZh)).append("\",\n")
            sb.append("      \"species\": \"").append(part.species.id).append("\",\n")
            sb.append("      \"stlFilename\": \"").append(assembly.type.id).append('_').append(part.id).append(".stl\",\n")
            sb.append("      \"vertexCount\": ").append(part.mesh.vertexCount).append(",\n")
            sb.append("      \"triangleCount\": ").append(part.mesh.triangleCount).append(",\n")
            sb.append("      \"sizeMm\": [").append(f2(b.sizeX)).append(", ").append(f2(b.sizeY)).append(", ").append(f2(b.sizeZ)).append("]\n")
            sb.append("    }").append(if (i + 1 < assembly.parts.size) "," else "").append('\n')
        }
        sb.append("  ],\n")
        sb.append("  \"disassemblySequence\": [\n")
        val steps = solveSteps.orEmpty()
        steps.forEachIndexed { i, step ->
            sb.append("    {\"step\": ").append(step.stepIndex)
                .append(", \"partId\": \"").append(escapeJson(step.partId))
                .append("\", \"axis\": \"").append(step.axis.code).append("\"}")
                .append(if (i + 1 < steps.size) "," else "").append('\n')
        }
        sb.append("  ]\n")
        sb.append("}\n")
        return sb.toString()
    }

    /**
     * Generates a collision-resistant snapshot stem encoding joint type, dimensions, tolerance, and timestamp.
     */
    fun snapshotStem(assembly: MortiseAssembly, timestampTag: String): String {
        val p = assembly.params
        val wInt = p.beamWidthMm.toInt()
        val rInt = (p.tenonLengthRatio * 100f).toInt()
        val aInt = (assembly.effectiveDovetailAngleDeg * 10f).toInt()
        val tInt = (p.toleranceMm * 100f).toInt()
        return "${assembly.type.id}_w${wInt}_r${rInt}_a${aInt}_t${tInt}_$timestampTag"
    }

    /**
     * Atomically bundles all closed-manifold part STL files + the matching `.mortise.json` blueprint
     * + `README_PRINT.txt` from a single [MortiseAssembly] snapshot into one self-contained `.zip`.
     * Guarantees STL geometry and JSON metadata can never drift out of sync across re-exports.
     */
    fun exportManufacturingZipBytes(
        assembly: MortiseAssembly,
        evaluation: MechanicsEvaluation = MechanicsEvaluator.evaluate(assembly),
        solveSteps: List<SolveStep>? = InterferenceEngine.solveDisassembly(assembly),
    ): ByteArray {
        val baos = ByteArrayOutputStream(64 * 1024)
        ZipOutputStream(baos).use { zos ->
            val stlMap = exportAssemblyMultiPartAsciiStl(assembly)
            for ((filename, content) in stlMap) {
                zos.putNextEntry(ZipEntry(filename))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            val json = exportBlueprintJson(assembly, evaluation, solveSteps)
            zos.putNextEntry(ZipEntry("${assembly.type.id}.mortise.json"))
            zos.write(json.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            val b = assembly.boundsMm
            val readme = buildString {
                appendLine("MortiseSpace Manufacturing Package (${BLUEPRINT_SCHEMA_VERSION})")
                appendLine("Joint: ${assembly.type.displayNameZh} (${assembly.type.displayNameEn})")
                appendLine("Units: mm (Closed Watertight 2-Manifold Multi-Part STL)")
                appendLine("Outer Bounds: ${f2(b.sizeX)} x ${f2(b.sizeY)} x ${f2(b.sizeZ)} mm")
                appendLine("Beam Width: ${f2(assembly.params.beamWidthMm)} mm | Ratio: ${f2(assembly.params.tenonLengthRatio)}x")
                appendLine("Requested Angle: ${f2(assembly.params.dovetailAngleDeg)} deg | Effective Angle: ${f2(assembly.effectiveDovetailAngleDeg)} deg")
                appendLine("3D Print Tolerance: ${f2(assembly.params.toleranceMm)} mm")
                appendLine("Parts (${assembly.parts.size}): ${stlMap.keys.joinToString(", ")}")
                appendLine("Mechanics Notice: ${evaluation.disclaimerZh}")
            }
            zos.putNextEntry(ZipEntry("README_PRINT.txt"))
            zos.write(readme.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return baos.toByteArray()
    }

    /**
     * Parses core fields (`jointType` + `JointParams`) back from a `.mortise.json` blueprint string.
     */
    fun parseBlueprintCore(json: String): Pair<JointType, JointParams>? {
        val typeId = Regex("\"jointType\"\\s*:\\s*\"([^\"]+)\"").find(json)?.groupValues?.get(1) ?: return null
        val type = JointType.entries.firstOrNull { it.id == typeId } ?: return null
        fun readFloat(key: String): Float? =
            Regex("\"$key\"\\s*:\\s*(-?[0-9]+(?:\\.[0-9]+)?)").find(json)?.groupValues?.get(1)?.toFloatOrNull()

        val beamW = readFloat("beamWidthMm") ?: return null
        val tenonRatio = readFloat("tenonLengthRatio") ?: return null
        val angle = readFloat("dovetailAngleDeg") ?: return null
        val tol = readFloat("toleranceMm") ?: return null
        return type to JointParams(beamW, tenonRatio, angle, tol).validated()
    }

    private fun escapeJson(raw: String): String = raw
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")

    private fun f2(v: Float): String = String.format(Locale.US, "%.2f", v)
    private fun f3(v: Float): String = String.format(Locale.US, "%.3f", v)
    private fun f4(v: Float): String = String.format(Locale.US, "%.4f", v)
    private fun f6(v: Float): String = String.format(Locale.US, "%.6f", v)
}
