package com.bykite.mortisespace.mortisecore

import com.bykite.mortisespace.state.MortiseStudioStore as Store
import org.junit.Assert.*
import org.junit.Test

class TrialStoreTest {
    @Test fun v2ExampleBlueprintsKeepTypeAndDimensions() {
        val files = java.io.File("../examples/blueprints").listFiles { file -> file.name.endsWith(".mortise.json") }!!
        assertTrue(files.size >= 4)
        fun decode(json: String) = (MortiseBlueprintImporter.importJson(json) as BlueprintImportResult.Success).blueprint
        files.forEach { file ->
            val old = decode(file.readText())
            val assembly = MortiseJointFactory.generate(old.jointType, old.params)
            val new = decode(MortiseExporter.exportBlueprintJson(assembly))
            assertEquals(old.jointType, new.jointType)
            assertEquals(old.params, new.params)
        }
    }

    @Test fun switchingExamplesAndLeavingPreservesOriginalDesign() {
        Store.selectJoint(JointType.DOVETAIL)
        val design = Store.state.value
        try {
            Store.startTrial()
            assertTrue(Store.moveTrial("rail_x", 10f))
            assertTrue(Store.state.value.xrayMode)
            Store.moveTrial("rail_z", 12f)
            assertFalse(Store.state.value.xrayMode)
            Store.moveTrial("rail_x", 18f)
            assertTrue(Store.state.value.trial!!.solved)
            Store.startTrial(48f)
            assertEquals(0f, Store.state.value.trial!!.pose.x, 0f)
            Store.predict(false)
            Store.moveTrial("rail_z", 12f)
            assertTrue(Store.moveTrial("rail_x", 18f))
            Store.predict(true)
            assertEquals(false, Store.state.value.trial!!.prediction)
        } finally {
            Store.leaveTrial()
        }
        assertSame(design.assembly, Store.state.value.assembly)
        assertNull(Store.state.value.trial)
        assertEquals(design.challengeSession, Store.state.value.challengeSession)
    }

    @Test fun reverseStopsAreReportedAndCanBeUndone() {
        Store.startTrial(limit = 18f)
        try {
            repeat(30) {
                Store.moveTrial("rail_z", 14f)
                Store.moveTrial("rail_x", 45f)
                Store.moveTrial("rail_z", 0f)
                assertTrue(Store.moveTrial("rail_x", 0f))
                assertEquals(PullAxis.NEG_X, Store.state.value.trial!!.jam?.axis)
                Store.moveTrial("rail_z", 14f)
                Store.moveTrial("rail_x", 5f)
                assertTrue(Store.moveTrial("rail_z", 0f))
                Store.moveTrial("rail_x", 0f)
                Store.moveTrial("rail_z", 0f)
                assertEquals(CornerTrial(limit = 18f), Store.state.value.trial!!.pose)
            }
        } finally {
            Store.leaveTrial()
        }
    }

    @Test fun examStartsWithoutAnswerAndPreventsTour() {
        Store.selectJoint(JointType.ZONGJIAO_CORNER)
        try {
            Store.toggleBlindExamMode(true)
            Store.startQuickTour()
            assertNull(Store.state.value.selectedPartId)
            assertFalse(Store.state.value.tourActive)
            Store.resetAssemblyView()
            assertNull(Store.state.value.selectedPartId)
        } finally {
            Store.toggleBlindExamMode(false)
            Store.resetAssemblyView()
        }
    }
}
