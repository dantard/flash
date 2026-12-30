package com.kneadingcat.flash

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationPlanTest {
    private fun n(pkg: String, title: String) = OpenNotification(pkg, title)

    @Test fun onePerAppInTheOrderListed() {
        val plan = NotificationPlan.plan(listOf(n("wa", "Ana"), n("tg", "Luis"), n("wa", "Marta")))
        assertEquals(listOf(AlertPlan("wa", listOf("Ana", "Marta")), AlertPlan("tg", listOf("Luis"))), plan)
    }

    @Test fun sameSenderOnceAndIgnoringCaseAndSpaces() {
        val plan = NotificationPlan.plan(listOf(n("wa", "Ana"), n("wa", "  ana "), n("wa", "Ana")))
        assertEquals(listOf(AlertPlan("wa", listOf("Ana"))), plan)
    }

    @Test fun blankTitlesAreSkipped() {
        assertEquals(emptyList<AlertPlan>(), NotificationPlan.plan(listOf(n("wa", ""), n("wa", "   "))))
    }

    @Test fun nothingChosenNothingToCreate() {
        assertEquals(emptyList<AlertPlan>(), NotificationPlan.plan(emptyList()))
    }
}
