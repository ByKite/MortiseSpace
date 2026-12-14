package com.bykite.mortisespace.mortisecore

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.roundToLong

data class ManufacturingBundleData(
    val zipBytes: ByteArray,
    val stlFiles: Map<String, String>,
    val blueprintJson: String,
    val totalStlBytes: Long,
)

/**
 * Pure-Kotlin multi-part STL (ASCII & Binary), 1:1 section SVG, 5-step FDM fit gauge pack,
 * and open `.mortise.json` blueprint exporter.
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
     * Single-pass manufacturing bundle builder: serializes every part STL and `.mortise.json` once,
     * bundles them with `README_PRINT.txt` and (optionally) a 1:1 millimeter `section_1to1.svg`
     * cross-section drawing into one atomic ZIP archive.
     */
    fun buildManufacturingBundle(
        assembly: MortiseAssembly,
        evaluation: MechanicsEvaluation = MechanicsEvaluator.evaluate(assembly),
        solveSteps: List<SolveStep>? = InterferenceEngine.solveDisassembly(assembly),
        includeSectionSvg: Boolean = true,
    ): ManufacturingBundleData {
        val stlMap = exportAssemblyMultiPartAsciiStl(assembly)
        val json = exportBlueprintJson(assembly, evaluation, solveSteps)
        val b = assembly.boundsMm
        val readme = buildString {
            appendLine("MortiseSpace Manufacturing Package ($BLUEPRINT_SCHEMA_VERSION)")
            appendLine("Joint: ${assembly.type.displayNameZh} (${assembly.type.displayNameEn})")
            appendLine("Units: mm (Closed Watertight 2-Manifold Multi-Part STL)")
            appendLine("Outer Bounds: ${f2(b.sizeX)} x ${f2(b.sizeY)} x ${f2(b.sizeZ)} mm")
            appendLine("Beam Width: ${f2(assembly.params.beamWidthMm)} mm | Ratio: ${f2(assembly.params.tenonLengthRatio)}x")
            appendLine("Requested Angle: ${f2(assembly.params.dovetailAngleDeg)} deg | Effective Angle: ${f2(assembly.effectiveDovetailAngleDeg)} deg")
            appendLine("Min Wall Thickness: ${f2(assembly.minWallThicknessMm)} mm | 3D Print Tolerance: ${f2(assembly.params.toleranceMm)} mm")
            appendLine("Parts (${assembly.parts.size}): ${stlMap.keys.joinToString(", ")}")
            if (includeSectionSvg) {
                appendLine("Section Drawing: section_1to1.svg (1:1 mm scale mid-plane cross-section)")
            }
            appendLine("Mechanics Notice: ${evaluation.disclaimerZh}")
        }

        var totalStlBytes = 0L
        val baos = ByteArrayOutputStream(64 * 1024)
        ZipOutputStream(baos).use { zos ->
            for ((filename, content) in stlMap) {
                val raw = content.toByteArray(Charsets.UTF_8)
                totalStlBytes += raw.size.toLong()
                zos.putNextEntry(ZipEntry(filename))
                zos.write(raw)
                zos.closeEntry()
            }
            zos.putNextEntry(ZipEntry("${assembly.type.id}.mortise.json"))
            zos.write(json.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("README_PRINT.txt"))
            zos.write(readme.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            if (includeSectionSvg) {
                val slice = SectionAnalyzer.sliceAssembly(assembly, SliceAxis.Z, 0.50f)
                val svg = exportSectionSvg(assembly, slice)
                zos.putNextEntry(ZipEntry("section_1to1.svg"))
                zos.write(svg.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return ManufacturingBundleData(
            zipBytes = baos.toByteArray(),
            stlFiles = stlMap,
            blueprintJson = json,
            totalStlBytes = totalStlBytes,
        )
    }

    /**
     * Atomically bundles all closed-manifold part STL files + the matching `.mortise.json` blueprint
     * + `README_PRINT.txt` (exact `assembly.parts.size + 2` ZIP entries) from a single snapshot.
     */
    fun exportManufacturingZipBytes(
        assembly: MortiseAssembly,
        evaluation: MechanicsEvaluation = MechanicsEvaluator.evaluate(assembly),
        solveSteps: List<SolveStep>? = InterferenceEngine.solveDisassembly(assembly),
    ): ByteArray = buildManufacturingBundle(
        assembly = assembly,
        evaluation = evaluation,
        solveSteps = solveSteps,
        includeSectionSvg = false,
    ).zipBytes

    /**
     * Exports a true 1:1 millimeter-scale SVG cross-section drawing for [slice], with
     * wood-species color coding, clean outer contour strokes, 10mm physical scale bar,
     * and measured cross-section area annotation.
     */
    fun exportSectionSvg(assembly: MortiseAssembly, slice: AssemblySliceResult): String {
        val b = assembly.boundsMm
        val minU: Float
        val maxU: Float
        val minV: Float
        val maxV: Float
        val planeAxesLabel: String
        when (slice.axis) {
            SliceAxis.X -> {
                minU = b.minZ; maxU = b.maxZ
                minV = -b.maxY; maxV = -b.minY
                planeAxesLabel = "Z-Y"
            }
            SliceAxis.Y -> {
                minU = b.minX; maxU = b.maxX
                minV = b.minZ; maxV = b.maxZ
                planeAxesLabel = "X-Z"
            }
            SliceAxis.Z -> {
                minU = b.minX; maxU = b.maxX
                minV = -b.maxY; maxV = -b.minY
                planeAxesLabel = "X-Y"
            }
        }

        val spanU = (maxU - minU).coerceAtLeast(10f)
        val spanV = (maxV - minV).coerceAtLeast(10f)
        val marginSide = 14f
        val marginTop = 18f
        val marginBottom = 20f
        val viewW = spanU + marginSide * 2f
        val viewH = spanV + marginTop + marginBottom

        fun mapU(x: Float, y: Float, z: Float): Float {
            val u = when (slice.axis) {
                SliceAxis.X -> z
                SliceAxis.Y -> x
                SliceAxis.Z -> x
            }
            return marginSide + (u - minU)
        }

        fun mapV(x: Float, y: Float, z: Float): Float {
            val v = when (slice.axis) {
                SliceAxis.X -> -y
                SliceAxis.Y -> z
                SliceAxis.Z -> -y
            }
            return marginTop + (v - minV)
        }

        val sb = StringBuilder(4096)
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"${f2(viewW)}mm\" height=\"${f2(viewH)}mm\" ")
        sb.append("viewBox=\"0 0 ${f2(viewW)} ${f2(viewH)}\">\n")
        sb.append("  <rect x=\"0\" y=\"0\" width=\"${f2(viewW)}\" height=\"${f2(viewH)}\" fill=\"#FAF6EE\" stroke=\"#C9B99F\" stroke-width=\"0.4\"/>\n")

        // Subtle 10mm drafting grid inside assembly envelope
        sb.append("  <g stroke=\"#E7DFD0\" stroke-width=\"0.2\">\n")
        var gx = 0f
        while (gx <= spanU + 0.01f) {
            val xPos = marginSide + gx
            sb.append("    <line x1=\"${f2(xPos)}\" y1=\"${f2(marginTop)}\" x2=\"${f2(xPos)}\" y2=\"${f2(marginTop + spanV)}\"/>\n")
            gx += 10f
        }
        var gy = 0f
        while (gy <= spanV + 0.01f) {
            val yPos = marginTop + gy
            sb.append("    <line x1=\"${f2(marginSide)}\" y1=\"${f2(yPos)}\" x2=\"${f2(marginSide + spanU)}\" y2=\"${f2(yPos)}\"/>\n")
            gy += 10f
        }
        sb.append("  </g>\n")

        // Assembly outer bounds reference frame
        sb.append("  <rect x=\"${f2(marginSide)}\" y=\"${f2(marginTop)}\" width=\"${f2(spanU)}\" height=\"${f2(spanV)}\" ")
        sb.append("fill=\"none\" stroke=\"#A9947A\" stroke-width=\"0.3\" stroke-dasharray=\"2,1.5\"/>\n")

        // Section cap geometry per part
        data class QPoint(val qx: Long, val qy: Long)
        data class UndirectedEdge(val a: QPoint, val b: QPoint)

        fun quantize2D(u: Float, v: Float): QPoint = QPoint((u * 100.0).roundToLong(), (v * 100.0).roundToLong())
        fun edgeKey(a: QPoint, b: QPoint): UndirectedEdge =
            if (a.qx < b.qx || (a.qx == b.qx && a.qy <= b.qy)) UndirectedEdge(a, b) else UndirectedEdge(b, a)

        for (sliced in slice.parts) {
            val cap = sliced.capMesh ?: continue
            if (cap.triangleCount <= 0) continue
            val partMeta = assembly.partById(sliced.partId)
            val fillHex = partMeta?.species?.baseHex ?: "#8C6239"
            val pos = cap.positions
            val idx = cap.indices

            val edgeCounts = HashMap<UndirectedEdge, Int>(idx.size)
            val edgeCoords = HashMap<UndirectedEdge, FloatArray>(idx.size)

            sb.append("  <g id=\"part_${escapeXml(sliced.partId)}\">\n")
            var t = 0
            while (t + 2 < idx.size) {
                val i0 = idx[t] * 3
                val i1 = idx[t + 1] * 3
                val i2 = idx[t + 2] * 3
                t += 3
                if (i0 + 2 >= pos.size || i1 + 2 >= pos.size || i2 + 2 >= pos.size) continue

                val u0 = mapU(pos[i0], pos[i0 + 1], pos[i0 + 2])
                val v0 = mapV(pos[i0], pos[i0 + 1], pos[i0 + 2])
                val u1 = mapU(pos[i1], pos[i1 + 1], pos[i1 + 2])
                val v1 = mapV(pos[i1], pos[i1 + 1], pos[i1 + 2])
                val u2 = mapU(pos[i2], pos[i2 + 1], pos[i2 + 2])
                val v2 = mapV(pos[i2], pos[i2 + 1], pos[i2 + 2])

                sb.append("    <polygon points=\"${f2(u0)},${f2(v0)} ${f2(u1)},${f2(v1)} ${f2(u2)},${f2(v2)}\" ")
                sb.append("fill=\"$fillHex\" fill-opacity=\"0.86\" stroke=\"$fillHex\" stroke-width=\"0.08\"/>\n")

                val q0 = quantize2D(u0, v0)
                val q1 = quantize2D(u1, v1)
                val q2 = quantize2D(u2, v2)
                val triEdges = arrayOf(
                    edgeKey(q0, q1) to floatArrayOf(u0, v0, u1, v1),
                    edgeKey(q1, q2) to floatArrayOf(u1, v1, u2, v2),
                    edgeKey(q2, q0) to floatArrayOf(u2, v2, u0, v0),
                )
                for ((ek, coords) in triEdges) {
                    edgeCounts[ek] = (edgeCounts[ek] ?: 0) + 1
                    edgeCoords.putIfAbsent(ek, coords)
                }
            }

            // Crisp perimeter boundary lines only
            for ((ek, count) in edgeCounts) {
                if (count == 1) {
                    val c = edgeCoords[ek] ?: continue
                    sb.append("    <line x1=\"${f2(c[0])}\" y1=\"${f2(c[1])}\" x2=\"${f2(c[2])}\" y2=\"${f2(c[3])}\" ")
                    sb.append("stroke=\"#2B1D14\" stroke-width=\"0.38\" stroke-linecap=\"round\"/>\n")
                }
            }
            sb.append("  </g>\n")
        }

        // Title & measured section area header
        val titleLine = "${assembly.type.displayNameZh} (${assembly.type.displayNameEn}) | " +
            "${slice.axis.labelZh} ${slice.axis.code}=${f2(slice.planeCoordMm)}mm ($planeAxesLabel) | " +
            "Area ${f1(slice.totalSectionAreaMm2)} mm² | 1:1 mm"
        sb.append("  <text x=\"${f2(marginSide)}\" y=\"7.5\" font-family=\"sans-serif\" font-size=\"3.6\" font-weight=\"bold\" fill=\"#2B1D14\">")
        sb.append(escapeXml(titleLine)).append("</text>\n")
        sb.append("  <text x=\"${f2(marginSide)}\" y=\"12.5\" font-family=\"sans-serif\" font-size=\"2.8\" fill=\"#665243\">")
        sb.append(
            escapeXml(
                "Beam ${f1(assembly.params.beamWidthMm)}mm | Ratio ${f2(assembly.params.tenonLengthRatio)}x | " +
                    "Tolerance ${f2(assembly.params.toleranceMm)}mm | Bounds ${f1(spanU)} x ${f1(spanV)} mm",
            ),
        ).append("</text>\n")

        // 10mm physical 1:1 scale bar at bottom-left
        val barY = marginTop + spanV + 7.5f
        val barLen = if (spanU >= 25f) 20f else 10f
        sb.append("  <g id=\"scale_bar\">\n")
        sb.append("    <line x1=\"${f2(marginSide)}\" y1=\"${f2(barY)}\" x2=\"${f2(marginSide + barLen)}\" y2=\"${f2(barY)}\" stroke=\"#2B1D14\" stroke-width=\"0.6\"/>\n")
        sb.append("    <line x1=\"${f2(marginSide)}\" y1=\"${f2(barY - 1.5f)}\" x2=\"${f2(marginSide)}\" y2=\"${f2(barY + 1.5f)}\" stroke=\"#2B1D14\" stroke-width=\"0.45\"/>\n")
        sb.append("    <line x1=\"${f2(marginSide + barLen)}\" y1=\"${f2(barY - 1.5f)}\" x2=\"${f2(marginSide + barLen)}\" y2=\"${f2(barY + 1.5f)}\" stroke=\"#2B1D14\" stroke-width=\"0.45\"/>\n")
        if (barLen >= 20f) {
            sb.append("    <line x1=\"${f2(marginSide + 10f)}\" y1=\"${f2(barY - 1.1f)}\" x2=\"${f2(marginSide + 10f)}\" y2=\"${f2(barY + 1.1f)}\" stroke=\"#2B1D14\" stroke-width=\"0.35\"/>\n")
        }
        sb.append("    <text x=\"${f2(marginSide)}\" y=\"${f2(barY + 5.0f)}\" font-family=\"sans-serif\" font-size=\"2.9\" fill=\"#2B1D14\">")
        sb.append("${barLen.toInt()} mm (1:1 Scale)</text>\n")
        sb.append("  </g>\n")

        // Compact legend summary at bottom-right
        val legendText = slice.parts.filter { it.sectionAreaMm2 > 0.1f }.joinToString(" | ") { sp ->
            val name = assembly.partById(sp.partId)?.displayNameZh?.substringAfter("·") ?: sp.partId
            "$name: ${f1(sp.sectionAreaMm2)}mm²"
        }.ifBlank { "No intersecting solid at this plane" }
        sb.append("  <text x=\"${f2(marginSide + barLen + 6f)}\" y=\"${f2(barY + 5.0f)}\" font-family=\"sans-serif\" font-size=\"2.6\" fill=\"#5C4636\">")
        sb.append(escapeXml(legendText)).append("</text>\n")

        sb.append("</svg>\n")
        return sb.toString()
    }

    /**
     * Generates a 5-step 3D-printing fit calibration pack (`tol_010mm/`..`tol_030mm/`),
     * containing full watertight multi-part STLs and `.mortise.json` for each clearance tier,
     * plus `calibration.csv` and `README_CALIBRATION.txt` at archive root.
     */
    fun exportFitCalibrationZipBytes(
        type: JointType,
        baseParams: JointParams,
        clearancesMm: List<Float> = listOf(0.10f, 0.15f, 0.20f, 0.25f, 0.30f),
    ): ByteArray {
        require(clearancesMm.isNotEmpty()) { "clearancesMm must not be empty" }
        require(clearancesMm.all { it.isFinite() && it >= 0f }) { "All clearances must be finite and >= 0" }

        val csv = StringBuilder(1024)
        csv.appendLine(
            "folder,joint_type,tolerance_mm,beam_width_mm,tenon_ratio,effective_dovetail_deg," +
                "min_wall_mm,parts,triangles,bounds_x_mm,bounds_y_mm,bounds_z_mm," +
                "initial_overlaps,solvable,critical_neck_mm2,fit_note",
        )

        val baos = ByteArrayOutputStream(128 * 1024)
        ZipOutputStream(baos).use { zos ->
            val usedFolders = HashSet<String>()
            for (rawTol in clearancesMm) {
                val clampedTol = rawTol.coerceIn(JointParams.MIN_TOLERANCE_MM, JointParams.MAX_TOLERANCE_MM)
                val hundredths = (clampedTol * 100f + 0.5f).toInt()
                var folder = String.format(Locale.US, "tol_%03dmm", hundredths)
                var suffix = 2
                while (!usedFolders.add(folder)) {
                    folder = String.format(Locale.US, "tol_%03dmm_%d", hundredths, suffix++)
                }

                val tierParams = baseParams.copy(toleranceMm = clampedTol).validated()
                val assembly = MortiseJointFactory.generate(type, tierParams)
                val evaluation = MechanicsEvaluator.evaluate(assembly)
                val solveSteps = InterferenceEngine.solveDisassembly(assembly)
                val overlaps = InterferenceEngine.findInitialOverlaps(assembly).size
                val b = assembly.boundsMm

                val stlMap = exportAssemblyMultiPartAsciiStl(assembly)
                for ((filename, content) in stlMap) {
                    zos.putNextEntry(ZipEntry("$folder/$filename"))
                    zos.write(content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
                val json = exportBlueprintJson(assembly, evaluation, solveSteps)
                zos.putNextEntry(ZipEntry("$folder/${type.id}.mortise.json"))
                zos.write(json.toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                val fitNote = when {
                    clampedTol <= 0.12f -> "SLA resin / tuned press-fit"
                    clampedTol <= 0.18f -> "Calibrated FDM firm push-fit"
                    clampedTol <= 0.23f -> "Recommended standard FDM 0.4mm nozzle"
                    clampedTol <= 0.28f -> "Smooth sliding FDM / PETG"
                    else -> "Easy classroom demo / forgiving printer"
                }
                csv.appendLine(
                    listOf(
                        folder,
                        type.id,
                        f2(clampedTol),
                        f2(tierParams.beamWidthMm),
                        f2(tierParams.tenonLengthRatio),
                        f2(assembly.effectiveDovetailAngleDeg),
                        f2(assembly.minWallThicknessMm),
                        assembly.parts.size.toString(),
                        assembly.totalTriangles.toString(),
                        f2(b.sizeX),
                        f2(b.sizeY),
                        f2(b.sizeZ),
                        overlaps.toString(),
                        (solveSteps != null).toString(),
                        f2(evaluation.criticalNeckAreaMm2),
                        fitNote,
                    ).joinToString(","),
                )
            }

            zos.putNextEntry(ZipEntry("calibration.csv"))
            zos.write(csv.toString().toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            val readme = buildString {
                appendLine("MortiseSpace 5-Step 3D Print Fit Calibration Pack ($BLUEPRINT_SCHEMA_VERSION)")
                appendLine("Joint: ${type.displayNameZh} (${type.displayNameEn})")
                appendLine("Base Parameters: beamWidth=${f1(baseParams.beamWidthMm)}mm, ratio=${f2(baseParams.tenonLengthRatio)}x, angle=${f1(baseParams.dovetailAngleDeg)}deg")
                appendLine("Tiers (${clearancesMm.size}): ${clearancesMm.joinToString(", ") { "${f2(it)}mm" }}")
                appendLine()
                appendLine("Printing Guide:")
                appendLine("1. Slice each tol_XXXmm/ folder with identical settings (0.20mm layer height, 3 perimeters, 15-20% gyroid infill, elephant-foot compensation 0.10mm).")
                appendLine("2. Print without support if oriented flat on the largest face, or use tree supports for overhanging pegs.")
                appendLine("3. Test-assemble from tightest (tol_010mm) upward until parts slide smoothly with tactile wood-like damping.")
                appendLine("4. Record the winning tolerance in MortiseSpace Right Workshop panel for all future exports on this printer/filament.")
                appendLine("5. See calibration.csv for exact bounds, wall thickness, and triangle counts per tier.")
            }
            zos.putNextEntry(ZipEntry("README_CALIBRATION.txt"))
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

    private fun escapeXml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private fun f1(v: Float): String = String.format(Locale.US, "%.1f", v)
    private fun f2(v: Float): String = String.format(Locale.US, "%.2f", v)
    private fun f3(v: Float): String = String.format(Locale.US, "%.3f", v)
    private fun f4(v: Float): String = String.format(Locale.US, "%.4f", v)
    private fun f6(v: Float): String = String.format(Locale.US, "%.6f", v)
}
