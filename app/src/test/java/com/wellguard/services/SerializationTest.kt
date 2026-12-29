package com.wellguard.services

import com.wellguard.data.AppConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.Assert.assertThrows

class SerializationTest {

  @Test
  fun cycleStateRoundTrip() {
    val original = CycleState(
      packageName = "com.android.chrome",
      phase = CycleState.Phase.FREEZE,
      phaseStartedAt = 1000L,
      phaseEndsAt = 2000L,
      useWindowMinutes = 10.0,
      freezeWindowMinutes = 60.0,
    )
    assertEquals(original, CycleState.fromJson(original.toJson()))
  }

  @Test
  fun cycleStateInvalidPhaseThrows() {
    assertThrows(IllegalArgumentException::class.java) {
      CycleState.fromJson(
        """{"packageName":"com.example","phase":"BOGUS","phaseStartedAt":1,"phaseEndsAt":2,"useWindowMinutes":1.0,"freezeWindowMinutes":2.0}""",
      )
    }
  }

  @Test
  fun zenScheduleRoundTrip() {
    val original = ZenSchedule(
      startMinuteOfDay = 23 * 60,
      endMinuteOfDay = 9 * 60,
      daysOfWeek = listOf(1, 3),
      allowedPackages = listOf("com.example.dialer", "com.example.sms"),
      allowBrowser = true,
      isActive = true,
    )
    assertEquals(original, ZenSchedule.fromJson(original.toJson()))
  }

  @Test
  fun zenScheduleMissingBooleansDefaultFalse() {
    val parsed = ZenSchedule.fromJson(
      """{"startMinuteOfDay":600,"endMinuteOfDay":660,"daysOfWeek":[],"allowedPackages":["com.example"]}""",
    )
    assertFalse(parsed.allowBrowser)
    assertFalse(parsed.isActive)
    assertEquals(600, parsed.startMinuteOfDay)
  }

  @Test
  fun zenStateRoundTrip() {
    val original = ZenState(
      sessionStartedAt = 111L,
      sessionEndsAt = 222L,
      suspendedByZen = listOf("com.example.one", "com.example.two"),
    )
    assertEquals(original, ZenState.fromJson(original.toJson()))
  }

  @Test
  fun appConfigRoundTrip() {
    val original = AppConfig(
      packageName = "com.example.app",
      appName = "Example",
      useWindowMinutes = 0.3333,
      freezeWindowMinutes = 60.0,
      createdAt = 123456789L,
      updatedAt = 987654321L,
    )
    assertEquals(original, AppConfig.fromJsonObject(original.toJsonObject()))
  }

  @Test
  fun zenScheduleWithIdAndNameRoundTrip() {
    val original = ZenSchedule(
      startMinuteOfDay = 22 * 60,
      endMinuteOfDay = 8 * 60,
      daysOfWeek = listOf(1, 2, 3, 4, 5),
      allowedPackages = listOf("com.example.dialer"),
      allowBrowser = false,
      isActive = true,
      id = "profile-123",
      name = "Weekday focus",
    )
    assertEquals(original, ZenSchedule.fromJson(original.toJson()))
  }

  @Test
  fun zenScheduleLegacyJsonDefaultsIdAndName() {
    val parsed = ZenSchedule.fromJson(
      """{"startMinuteOfDay":600,"endMinuteOfDay":660,"daysOfWeek":[],"allowedPackages":["com.example"],"allowBrowser":true,"isActive":false}""",
    )
    assertEquals("default", parsed.id)
    assertEquals("Default", parsed.name)
  }

  @Test
  fun damagedAppConfigEntryDoesNotHideOthers() {
    val good = AppConfig("com.example.app", "Example", 10.0, 60.0, 1L, 2L)
    var damaged = 0
    val raw = """[{"packageName":"com.broken"},${good.toJsonObject()},7]"""
    assertEquals(listOf(good), AppConfig.listFromJson(raw) { damaged++ })
    assertEquals(2, damaged)
  }

  @Test
  fun unreadableAppConfigListIsEmpty() {
    assertEquals(emptyList<AppConfig>(), AppConfig.listFromJson("not json"))
  }
}
