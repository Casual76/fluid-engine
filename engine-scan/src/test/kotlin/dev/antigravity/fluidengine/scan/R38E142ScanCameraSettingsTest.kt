package dev.antigravity.fluidengine.scan

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R38 · E-142 (Pampa Archive): dopo «Non chiedere più» o due rifiuti della fotocamera (risposta negativa del launcher
 * con `shouldShowRequestPermissionRationale == false`), la schermata della fotocamera offre «Apri Impostazioni»
 * (`ACTION_APPLICATION_DETAILS_SETTINGS` col pacchetto dell'app) e ricontrolla il permesso al ritorno (`ON_RESUME`).
 * Prima della prima richiesta (dove `shouldShowRequestPermissionRationale` è anch'esso `false`), deve invece mostrare
 * ancora «Consenti la fotocamera».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R38E142ScanCameraSettingsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private class PermissionCamera : FluidScanCamera {
    override val aspect: Float = 3f / 4f
    override var ready: Boolean by mutableStateOf(false)
    override var problem: FluidScanCameraProblem? by mutableStateOf(FluidScanCameraProblem.Permission)
    override var torch: Boolean = false
    var permissionChecks: Int = 0
    var grantedInSystem: Boolean = false

    override fun permissionChanged() {
      permissionChecks++
      if (grantedInSystem) {
        problem = null
        ready = true
      }
    }

    @Composable
    override fun Preview(modifier: Modifier) {
      Box(modifier.background(Color.Black))
    }

    override suspend fun analyze(analyzer: (FluidScanFrame) -> Unit) {
      awaitCancellation()
    }

    override suspend fun capture(): Bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
  }

  private class FakeRegistryOwner(private val nextGrant: () -> Boolean) : ActivityResultRegistryOwner {
    val launchedPermissions = mutableListOf<String>()
    override val activityResultRegistry: ActivityResultRegistry = object : ActivityResultRegistry() {
      override fun <I, O> onLaunch(
        requestCode: Int,
        contract: ActivityResultContract<I, O>,
        input: I,
        options: ActivityOptionsCompat?,
      ) {
        if (input is String) launchedPermissions += input
        @Suppress("UNCHECKED_CAST")
        dispatchResult(requestCode, nextGrant() as O)
      }
    }
  }

  private class ControlledLifecycleOwner : LifecycleOwner {
    val registry = LifecycleRegistry(this).apply { currentState = Lifecycle.State.RESUMED }
    override val lifecycle: Lifecycle get() = registry
  }

  @Test fun `prima della richiesta mostra Consenti la fotocamera anche se rationale e' falso`() {
    val camera = PermissionCamera()
    shadowOf(compose.activity.packageManager).setShouldShowRequestPermissionRationale(Manifest.permission.CAMERA, false)
    val registryOwner = FakeRegistryOwner { false }

    compose.setContent {
      FluidTheme(EngineSettings()) {
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
          val state = rememberFluidScanState(FluidScanOptions(autoCapture = false))
          FluidDocumentScanner(state, camera, onDone = {}, onCancel = {})
        }
      }
    }

    compose.onNodeWithText("Consenti la fotocamera").assertIsDisplayed()
    assertTrue(compose.onAllNodesWithText("Apri Impostazioni").fetchSemanticsNodes().isEmpty())
    assertEquals(0, registryOwner.launchedPermissions.size)
  }

  @Test fun `primo rifiuto con rationale vero lascia Consenti la fotocamera, secondo rifiuto mostra Apri Impostazioni e ON_RESUME ricontrolla`() {
    val camera = PermissionCamera()
    val lifecycleOwner = ControlledLifecycleOwner()
    var rationale = true
    var grant = false
    val pm = shadowOf(compose.activity.packageManager)
    pm.setShouldShowRequestPermissionRationale(Manifest.permission.CAMERA, rationale)
    val registryOwner = FakeRegistryOwner {
      pm.setShouldShowRequestPermissionRationale(Manifest.permission.CAMERA, rationale)
      grant
    }

    compose.setContent {
      FluidTheme(EngineSettings()) {
        CompositionLocalProvider(
          LocalActivityResultRegistryOwner provides registryOwner,
          LocalLifecycleOwner provides lifecycleOwner,
        ) {
          val state = rememberFluidScanState(FluidScanOptions(autoCapture = false))
          FluidDocumentScanner(state, camera, onDone = {}, onCancel = {})
        }
      }
    }

    // 1) Primo rifiuto: Android dice shouldShowRequestPermissionRationale == true -> resta «Consenti la fotocamera».
    compose.onNodeWithText("Consenti la fotocamera").performClick()
    compose.waitForIdle()
    assertEquals(listOf(Manifest.permission.CAMERA), registryOwner.launchedPermissions)
    compose.onNodeWithText("Consenti la fotocamera").assertIsDisplayed()
    assertTrue(compose.onAllNodesWithText("Apri Impostazioni").fetchSemanticsNodes().isEmpty())
    assertNull(shadowOf(compose.activity).nextStartedActivity)

    // 2) Secondo rifiuto / «Non chiedere più»: rationale == false -> diventa «Apri Impostazioni».
    rationale = false
    compose.onNodeWithText("Consenti la fotocamera").performClick()
    compose.waitForIdle()
    assertEquals(2, registryOwner.launchedPermissions.size)
    compose.onNodeWithText("Apri Impostazioni").assertIsDisplayed()
    assertTrue(compose.onAllNodesWithText("Consenti la fotocamera").fetchSemanticsNodes().isEmpty())

    // 3) Tocco su «Apri Impostazioni»: apre ACTION_APPLICATION_DETAILS_SETTINGS col pacchetto dell'app.
    compose.onNodeWithText("Apri Impostazioni").performClick()
    compose.waitForIdle()
    assertEquals("non rilancia RequestPermission", 2, registryOwner.launchedPermissions.size)
    val launched: Intent? = shadowOf(compose.activity).nextStartedActivity
    assertNotNull("deve aprire le Impostazioni dell'app", launched)
    assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, launched!!.action)
    assertEquals("package", launched.data?.scheme)
    assertEquals(compose.activity.packageName, launched.data?.schemeSpecificPart)

    // 4) Ritorno dalle Impostazioni (ON_PAUSE -> ON_RESUME): ricontrolla il permesso.
    val checksBeforeResume = camera.permissionChecks
    camera.grantedInSystem = true
    compose.runOnIdle {
      lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
      lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }
    compose.waitForIdle()
    assertTrue("ON_RESUME deve chiamare camera.permissionChanged()", camera.permissionChecks > checksBeforeResume)
    assertNull("con il permesso concesso il problema sparisce", camera.problem)
    assertTrue(camera.ready)
  }
}
