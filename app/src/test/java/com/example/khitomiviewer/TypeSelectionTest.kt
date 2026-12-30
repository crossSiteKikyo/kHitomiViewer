package com.example.khitomiviewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TypeSelectionTest {
  @Test fun rejectsOnlyRemovingLastType() {
    val last = listOf(2L)
    assertEquals(last, updatedTypeIds(listOf(1L, 2L), 1L, false))
    assertNull(updatedTypeIds(last, 2L, false))
    assertEquals(listOf(2L, 3L), updatedTypeIds(last, 3L, true))
    assertEquals(last, updatedTypeIds(last, 2L, true))
  }

  @Test fun restoresVisibleTypesFromSavedSelection() {
    assertEquals(listOf(1L, 2L, 3L, 4L, 5L), enabledTypeIds("[]"))
    assertEquals(listOf(2L), enabledTypeIds("[2,2,99]"))
  }
}
