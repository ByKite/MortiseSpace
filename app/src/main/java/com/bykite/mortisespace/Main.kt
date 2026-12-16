package com.bykite.mortisespace

import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bykite.mortisespace.ui.bench.MortiseBenchStage
import com.bykite.mortisespace.ui.panels.CatalogChallengeWindow
import com.bykite.mortisespace.ui.panels.ParamWorkshopWindow
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.Form
import com.pico.spatial.ui.foundation.dsl.Placement
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.dsl.WindowContainerSize
import com.pico.spatial.ui.foundation.dsl.WorldScale
import com.pico.spatial.ui.platform.resize.ContainerResizeType

const val WINDOW_BENCH_ID = "mortise_bench"
const val WINDOW_CATALOG_ID = "catalog_challenge"
const val WINDOW_WORKSHOP_ID = "param_workshop"

internal val BENCH_W = 1320.dp
internal val BENCH_H = 1100.dp
internal val BENCH_D = 1320.dp
private val SIDE_PANEL_W = 420.dp
private val SIDE_PANEL_H = 820.dp

fun mainApp(scope: SpatialAppScope) = with(scope) {
    // Center Volumetric Stage (declared in AndroidManifest.xml as id = "mortise_bench", style = 2)
    DefaultWindowContainer {
        PicoTheme {
            MortiseBenchStage(
                modifier = Modifier.windowConstraints(
                    width = BENCH_W,
                    height = BENCH_H,
                    depth = BENCH_D,
                ),
            )
        }
    }

    // Left Planar Window: 识榫 (Catalog) / 解榫 (Challenge & Blind Exam) / 造榫 (Design Commissions)
    WindowContainer(
        id = WINDOW_CATALOG_ID,
        form = Form.Planar,
        resizeType = ContainerResizeType.ContentSize,
        defaultSize = WindowContainerSize(width = SIDE_PANEL_W, height = SIDE_PANEL_H, depth = 0.dp),
        worldScale = WorldScale.Fixed,
        enableMaterialBackground = false,
        placement = {
            val anchor = containers.firstOrNull { it.id == WINDOW_BENCH_ID } ?: containers.firstOrNull()
            if (anchor != null) Placement.left(anchor, 22.dp) else Placement.none()
        },
    ) {
        PicoTheme {
            CatalogChallengeWindow(
                modifier = Modifier.windowConstraints(width = SIDE_PANEL_W, height = SIDE_PANEL_H),
            )
        }
    }

    // Right Planar Window: Live Cross-Section, Parametric Controls, Mechanics & Manufacturing Export
    WindowContainer(
        id = WINDOW_WORKSHOP_ID,
        form = Form.Planar,
        resizeType = ContainerResizeType.ContentSize,
        defaultSize = WindowContainerSize(width = SIDE_PANEL_W, height = SIDE_PANEL_H, depth = 0.dp),
        worldScale = WorldScale.Fixed,
        enableMaterialBackground = false,
        placement = {
            val anchor = containers.firstOrNull { it.id == WINDOW_BENCH_ID } ?: containers.firstOrNull()
            if (anchor != null) Placement.right(anchor, 22.dp) else Placement.none()
        },
    ) {
        PicoTheme {
            ParamWorkshopWindow(
                modifier = Modifier.windowConstraints(width = SIDE_PANEL_W, height = SIDE_PANEL_H),
            )
        }
    }
}
