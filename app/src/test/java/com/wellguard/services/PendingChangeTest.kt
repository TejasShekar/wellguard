package com.wellguard.services

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingChangeTest {

  private fun change(
    type: PendingChange.Type,
    packageName: String? = null,
    payload: String? = null,
    requestedAt: Long = 1000L,
    effectiveAt: Long = 2000L,
  ): PendingChange = PendingChange(
    id = "test-id",
    type = type,
    packageName = packageName,
    payload = payload,
    requestedAt = requestedAt,
    effectiveAt = effectiveAt,
  )

  @Test
  fun stopCycleRoundTrip() {
    val original = change(PendingChange.Type.STOP_CYCLE, packageName = "com.android.chrome")
    assertEquals(original, PendingChange.fromJson(original.toJson()))
  }

  @Test
  fun removeGuardRoundTrip() {
    val original = change(PendingChange.Type.REMOVE_GUARD, packageName = "com.example.app")
    assertEquals(original, PendingChange.fromJson(original.toJson()))
  }

  @Test
  fun saveZenRoundTripPreservesPayload() {
    val schedule = ZenSchedule(
      startMinuteOfDay = 23 * 60,
      endMinuteOfDay = 9 * 60,
      daysOfWeek = listOf(1, 2),
      allowedPackages = listOf("com.example.dialer"),
      allowBrowser = false,
      isActive = true,
    )
    val original = change(PendingChange.Type.SAVE_ZEN, payload = schedule.toJson())
    val parsed = PendingChange.fromJson(original.toJson())
    assertEquals(original, parsed)
    assertEquals(schedule, ZenSchedule.fromJson(parsed.payload!!))
    assertNull(parsed.packageName)
  }

  @Test
  fun clearZenRoundTripHasNullFields() {
    val original = change(PendingChange.Type.CLEAR_ZEN)
    val parsed = PendingChange.fromJson(original.toJson())
    assertEquals(original, parsed)
    assertNull(parsed.packageName)
    assertNull(parsed.payload)
  }

  @Test
  fun endZenNowRoundTrip() {
    val original = change(PendingChange.Type.END_ZEN_NOW)
    assertEquals(original, PendingChange.fromJson(original.toJson()))
  }

  @Test
  fun isDueBoundary() {
    val c = change(PendingChange.Type.CLEAR_ZEN, effectiveAt = 1000L)
    assertFalse(c.isDue(999L))
    assertTrue(c.isDue(1000L))
    assertTrue(c.isDue(1001L))
  }

  @Test
  fun invalidTypeThrows() {
    assertThrows(IllegalArgumentException::class.java) {
      PendingChange.fromJson(
        """{"id":"x","type":"BOGUS","requestedAt":1,"effectiveAt":2}""",
      )
    }
  }

  @Test
  fun createProfileRoundTrip() {
    val payload = ZenSchedule(
      startMinuteOfDay = 1380,
      endMinuteOfDay = 540,
      daysOfWeek = emptyList(),
      allowedPackages = listOf("com.example.dialer"),
      allowBrowser = false,
      isActive = true,
      id = "p2",
      name = "Weekend",
    ).toJson()
    val original = change(PendingChange.Type.CREATE_PROFILE, payload = payload)
    assertEquals(original, PendingChange.fromJson(original.toJson()))
  }

  @Test
  fun switchProfileRoundTrip() {
    val original = change(PendingChange.Type.SWITCH_PROFILE, payload = "p2")
    assertEquals(original, PendingChange.fromJson(original.toJson()))
  }

  @Test
  fun deleteProfileRoundTrip() {
    val original = change(PendingChange.Type.DELETE_PROFILE, payload = "p2")
    assertEquals(original, PendingChange.fromJson(original.toJson()))
  }

  @Test
  fun delayIsSevenDays() {
    assertEquals(604800000L, PendingRepository.DELAY_MS)
  }

  @Test
  fun undoingZenKeepsARemovalRequest() {
    val zen = PendingChange.Type.entries.filter { change(it).isAboutZen }
    assertEquals(
      PendingChange.Type.entries - setOf(
        PendingChange.Type.STOP_CYCLE, PendingChange.Type.REMOVE_GUARD, PendingChange.Type.REMOVE_APP,
      ),
      zen,
    )
  }
}
