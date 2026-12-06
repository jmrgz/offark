package org.offark.app.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReadinessTest {
    private val plan = "mi_plan-plan-familiar"

    @Test
    fun nothingPrepared() {
        val r = Readiness.compute(kitReady = false, filledForms = emptySet(), planFormId = plan, zonesInstalled = 0)
        assertEquals(0, r.count)
        assertEquals(5, r.total)
        assertFalse(r.complete)
    }

    @Test
    fun eachStepFromItsOwnSource() {
        val r = Readiness.compute(
            kitReady = true,
            filledForms = setOf(MedicalCardData.HEALTH_PLAN, "mi_plan-puntos-encuentro"),
            planFormId = plan, zonesInstalled = 0,
        )
        assertEquals(setOf(ReadyStep.KIT, ReadyStep.MEDICAL), r.done)
        // Contacts and the family plan are separate forms; another form does not count for them.
        assertFalse(r.isDone(ReadyStep.CONTACTS))
        assertFalse(r.isDone(ReadyStep.PLAN))
    }

    @Test
    fun allFive() {
        val r = Readiness.compute(
            kitReady = true,
            filledForms = setOf(MedicalCardData.HEALTH_PLAN, MedicalCardData.CONTACTS_PLAN, plan),
            planFormId = plan, zonesInstalled = 2,
        )
        assertTrue(r.complete)
        assertEquals(ReadyStep.entries.toSet(), r.done)
    }

    @Test
    fun noPlanGuideMeansPlanPending() {
        val r = Readiness.compute(kitReady = false, filledForms = setOf(plan), planFormId = null, zonesInstalled = 1)
        assertEquals(setOf(ReadyStep.MAP), r.done)
    }
}
