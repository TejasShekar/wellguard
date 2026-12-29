package com.wellguard.services

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuspensionPlanTest {

  private val none = emptySet<String>()

  @Test
  fun appStaysSuspendedWhileEitherOwnerWantsIt() {
    assertTrue(SuspensionPlan.shouldSuspend("x", setOf("x"), none))
    assertTrue(SuspensionPlan.shouldSuspend("x", none, setOf("x"))) // cycle in USE during Zen
    assertTrue(SuspensionPlan.shouldSuspend("x", setOf("x"), setOf("x")))
    assertFalse(SuspensionPlan.shouldSuspend("x", none, none))
  }

  @Test
  fun firstEngageSuspendsEverythingNotAllowed() {
    val plan = SuspensionPlan.zenEngage(listOf("a", "b", "c"), setOf("b"), none, none)
    assertEquals(setOf("a", "c"), plan.suspend)
    assertEquals(none, plan.release)
    assertEquals(setOf("a"), plan.heldAfter(refusedSuspend = setOf("c"), refusedRelease = none))
  }

  @Test
  fun reEngageReleasesNewlyAllowedApp() {
    val plan = SuspensionPlan.zenEngage(listOf("a", "b"), setOf("b"), setOf("a", "b"), none)
    assertEquals(setOf("b"), plan.release)
    assertEquals(setOf("a"), plan.heldAfter(none, none))
  }

  @Test
  fun reEngageLeavesNewlyAllowedAppFrozenIfItsCycleIsFrozen() {
    val plan = SuspensionPlan.zenEngage(listOf("a", "b"), setOf("b"), setOf("a", "b"), setOf("b"))
    assertEquals(none, plan.release)
    assertEquals(setOf("a"), plan.heldAfter(none, none))
  }

  @Test
  fun appThatCouldNotBeReleasedStaysRecorded() {
    val plan = SuspensionPlan.zenEngage(listOf("a", "b"), setOf("b"), setOf("a", "b"), none)
    assertEquals(setOf("a", "b"), plan.heldAfter(none, refusedRelease = setOf("b")))
  }

  @Test
  fun totalFailureHoldsNothingOnFirstEngage() {
    val plan = SuspensionPlan.zenEngage(listOf("a", "b"), none, none, none)
    assertEquals(none, plan.heldAfter(setOf("a", "b"), none))
  }

  @Test
  fun totalFailureOnReEngageKeepsWhatWasHeld() {
    val plan = SuspensionPlan.zenEngage(listOf("a", "b"), none, setOf("a"), none)
    assertEquals(setOf("a"), plan.heldAfter(setOf("a", "b"), none))
  }

  @Test
  fun orphansAreSuspendedAppsWithNoOwner() {
    assertEquals(
      setOf("lost"),
      SuspensionPlan.orphans(listOf("frozen", "zen", "lost"), setOf("frozen"), setOf("zen")),
    )
  }

  @Test
  fun testStartNeverShortensLiveSession() {
    assertFalse(SuspensionPlan.testMayStart(liveSessionEndsAt = 9_000, testEndsAt = 1_000))
    assertFalse(SuspensionPlan.testMayStart(liveSessionEndsAt = 1_000, testEndsAt = 1_000))
    assertTrue(SuspensionPlan.testMayStart(liveSessionEndsAt = null, testEndsAt = 1_000))
    assertTrue(SuspensionPlan.testMayStart(liveSessionEndsAt = 500, testEndsAt = 1_000)) // stale
  }
}
