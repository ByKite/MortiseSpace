package com.bykite.mortisespace.mortisecore

import java.io.File
import java.util.Locale
import org.junit.Test
import org.junit.Assert.assertEquals

object MortiseKernelBenchmark {
    fun runAndFormatMarkdown(warmupRuns: Int, measuredRuns: Int): String = buildString {
        require(warmupRuns >= 0 && measuredRuns > 0)
        appendLine("# MortiseSpace 内核 JVM 性能基准测试报告（v2.0.0）")
        appendLine()
        appendLine("> **测试口径说明**：以下数据均为纯 Kotlin 内核 `mortisecore` 在桌面 JVM 下的单线程计算耗时，用于量化参数化网格重建、三维 SAT 六轴扫掠、实时实体剖切封口、BFS 拆解求解与 `.zip` 造物包生成的计算开销，**不包含** PICO OS 6 头显渲染、纹理上传、Spatial SDK 合成器及实体头显整帧耗时。")
        appendLine()
        appendLine("- **运行环境**：`${System.getProperty("os.name")}` / `${System.getProperty("os.arch")}` / Java `${System.getProperty("java.version")}`")
        appendLine("- **采样配置**：7 款内置木构默认参数（`36 mm / 0.85× / 14° / 0.20 mm`），每项预热 `$warmupRuns` 次后连续采样 `$measuredRuns` 次，采用最近秩分位数（P50 / P95 / Max）。")
        appendLine("- **一键复现命令**：")
        appendLine("  ```powershell")
        appendLine("  ./gradlew testDebugUnitTest --tests \"com.bykite.mortisespace.mortisecore.MortiseBenchmarkTest\" \"-Dmortise.benchmark.out=\$PWD/docs/BENCHMARK.md\" --rerun-tasks --no-daemon")
        appendLine("  ```")
        appendLine()
        appendLine("| 木构名称 | 构件数 / 三角面 | 核心操作 | P50 (ms) | P95 (ms) | Max (ms) |")
        appendLine("| :--- | :---: | :--- | ---: | ---: | ---: |")
        for (type in JointType.entries) {
            val a = MortiseJointFactory.generate(type)
            val meshMeta = "${a.parts.size} 件 / ${a.totalTriangles} 面"
            fun measure(label: String, task: () -> Int) {
                repeat(warmupRuns) { check(task() > 0) }
                val times = LongArray(measuredRuns) {
                    val start = System.nanoTime()
                    val result = task()
                    val elapsed = (System.nanoTime() - start).coerceAtLeast(1L)
                    check(result > 0)
                    elapsed
                }.sorted()
                fun ms(rank: Int) = String.format(Locale.ROOT, "%.4f", times[(rank * measuredRuns - 1) / 100] / 1e6)
                appendLine("| ${type.displayNameZh} | $meshMeta | $label | ${ms(50)} | ${ms(95)} | ${ms(100)} |")
            }
            measure("参数网格重建") { MortiseJointFactory.generate(type).totalTriangles }
            measure("全构件六轴 SAT 扫掠") {
                a.parts.sumOf { p -> PullAxis.entries.count { InterferenceEngine.checkAxialSweep(p, a.parts, it).canPullOut } }
            }
            measure("BFS 完整拆解求解") { InterferenceEngine.solveDisassembly(a)!!.size }
            measure("实时实体 Z 剖切封口") { SectionAnalyzer.sliceAssembly(a, SliceAxis.Z, 0.50f).totalSectionAreaMm2.toInt().coerceAtLeast(1) }
            measure("单次序列化 ZIP 造物包") { MortiseExporter.buildManufacturingBundle(a).zipBytes.size }
        }
    }
}

class MortiseBenchmarkTest {
    @Test fun benchmark() {
        val out = System.getProperty("mortise.benchmark.out")?.let(::File)
        val report = if (out == null) MortiseKernelBenchmark.runAndFormatMarkdown(3, 8)
            else MortiseKernelBenchmark.runAndFormatMarkdown(20, 60)
        val rows = report.lines().filter { it.startsWith("| ") }.drop(2)
        assertEquals(35, rows.size)
        for (row in rows) {
            val values = row.split('|').slice(4..6).map { it.trim().toDouble() }
            check(values.all { it.isFinite() && it >= 0.0 } && values == values.sorted())
        }
        if (out != null) {
            require(out.isAbsolute)
            out.parentFile?.mkdirs()
            out.writeText(report, Charsets.UTF_8)
        }
    }
}
