package dev.antigravity.fluidengine.sample.bilanci;

import static org.robolectric.util.reflector.Reflector.reflector;

import android.graphics.RecordingCanvas;
import android.graphics.RenderNode;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadows.ShadowNativeRecordingCanvas;
import org.robolectric.util.reflector.Direct;
import org.robolectric.util.reflector.ForType;

/**
 * F7.37 · Chi disegna chi: un RenderNode disegnato dentro la registrazione di un altro e' suo figlio nell'albero di HWUI
 * ({@link PathClipProbe}). Il disegno vero gira come sempre.
 */
@Implements(value = RecordingCanvas.class, minSdk = 29, callNativeMethodsByDefault = true)
public class ClipOutlineRecordingCanvas extends ShadowNativeRecordingCanvas {

  @RealObject private RecordingCanvas canvas;

  @Implementation
  protected void drawRenderNode(RenderNode renderNode) {
    PathClipProbe.child(renderNode);
    reflector(CanvasReflector.class, canvas).drawRenderNode(renderNode);
  }

  @ForType(RecordingCanvas.class)
  interface CanvasReflector {
    @Direct
    void drawRenderNode(RenderNode renderNode);
  }
}
