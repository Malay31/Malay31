package com.example

import com.example.ui.state.StartupViewModel
import org.junit.Assert.assertEquals
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun startupLoadingDuration_isTenSeconds() {
    assertEquals(10_000L, StartupViewModel.STARTUP_DURATION_MS)
  }
}
