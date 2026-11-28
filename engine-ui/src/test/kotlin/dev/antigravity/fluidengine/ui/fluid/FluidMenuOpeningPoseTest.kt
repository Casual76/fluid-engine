package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import dev.antigravity.fluidengine.ui.fluidphysics.FluidMorphMenuState
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class FluidMenuOpeningPoseTest {
  @Test fun waitsForGlassAfterTheOpeningAnimation() = runTest {
    val host = FluidGlassModalHostState()
    assertNull(host.menuOpeningPose)
    val observer = launch(start = CoroutineStart.UNDISPATCHED) { host.awaitNextMenuOpeningPose() }
    val request = checkNotNull(host.menuOpeningPose)
    val quiet = mutableStateOf(false)
    val publisher = launch(start = CoroutineStart.UNDISPATCHED) {
      request.publishWhenMenuQuiet(stillOpening = { true }, glassQuiet = { quiet.value })
    }
    runCurrent()
    assertFalse(observer.isCompleted)

    quiet.value = true
    Snapshot.sendApplyNotifications()
    runCurrent()
    assertTrue(publisher.isCompleted)
    assertTrue(observer.isCompleted)
    assertNull(host.menuOpeningPose)
  }

  @Test fun aDismissedMenuCannotPublishItsOpeningPose() = runTest {
    val host = FluidGlassModalHostState()
    val observer = launch(start = CoroutineStart.UNDISPATCHED) { host.awaitNextMenuOpeningPose() }
    val request = checkNotNull(host.menuOpeningPose)
    val opening = mutableStateOf(true)
    val publisher = launch(start = CoroutineStart.UNDISPATCHED) {
      request.publishWhenMenuQuiet(stillOpening = { opening.value }, glassQuiet = { false })
    }
    runCurrent()
    opening.value = false
    Snapshot.sendApplyNotifications()
    runCurrent()

    assertTrue(publisher.isCompleted)
    assertFalse(observer.isCompleted)
    observer.cancelAndJoin()
    assertNull(host.menuOpeningPose)
  }

  @Test fun disablingTheMeasurementStopsTheQuietObserver() = runTest {
    val menu = FluidMorphMenuState()
    assertNull(menu.menuOpeningPose)
    val observer = launch(start = CoroutineStart.UNDISPATCHED) { menu.awaitNextMenuOpeningPose() }
    val request = checkNotNull(menu.menuOpeningPose)
    val publisher = launch(start = CoroutineStart.UNDISPATCHED) {
      request.publishWhenMenuQuiet(stillOpening = { true }, glassQuiet = { false })
    }
    runCurrent()
    assertFalse(publisher.isCompleted)

    observer.cancelAndJoin()
    runCurrent()
    assertTrue(publisher.isCompleted)
    assertNull(menu.menuOpeningPose)
  }
}
