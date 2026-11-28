package dev.antigravity.fluidengine.sample.bilanci;

import static org.robolectric.util.reflector.Reflector.reflector;

import android.graphics.Outline;
import android.graphics.RecordingCanvas;
import android.graphics.RenderNode;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.util.reflector.Direct;
import org.robolectric.util.reflector.ForType;

/**
 * F7.37 · I contorni che un RenderNode riceve e se ci ritaglia, e l'albero dei RenderNode come HWUI lo disegna: chi
 * registra chi ({@link PathClipProbe}). Sopra {@link CountingRenderNode}, che resta com'è (le fabbriche dei bilanci si
 * contano ancora): qui si aggiungono il contorno ({@code setOutline}), il ritaglio al contorno ({@code setClipToOutline})
 * e la pila delle registrazioni. Tutto gira come sempre: il metodo vero e' chiamato dopo.
 *
 * <p>Sul telefono un RenderNode che ritaglia a un contorno con un percorso fa a HWUI un {@code clipPath} antialias, e
 * Skia lo fa con una maschera disegnata dalla CPU per ogni disegno sotto il ritaglio (vedi il rapporto di F7.37). Al PC
 * la maschera non c'e': si conta la sua causa.
 */
@Implements(value = RenderNode.class, minSdk = 29, callNativeMethodsByDefault = true)
public class ClipOutlineRenderNode extends CountingRenderNode {

  @RealObject private RenderNode realNode;

  @Override
  @Implementation
  protected RecordingCanvas beginRecording(int width, int height) {
    PathClipProbe.begin(realNode);
    return super.beginRecording(width, height);
  }

  @Override
  @Implementation
  protected void endRecording() {
    super.endRecording();
    PathClipProbe.end(realNode);
  }

  @Implementation
  protected boolean setOutline(Outline outline) {
    PathClipProbe.outline(realNode, outline);
    return reflector(OutlineReflector.class, realNode).setOutline(outline);
  }

  @Implementation
  protected boolean setClipToOutline(boolean clipToOutline) {
    PathClipProbe.clipToOutline(realNode, clipToOutline);
    return reflector(OutlineReflector.class, realNode).setClipToOutline(clipToOutline);
  }

  @ForType(RenderNode.class)
  interface OutlineReflector {
    @Direct
    boolean setOutline(Outline outline);

    @Direct
    boolean setClipToOutline(boolean clipToOutline);
  }
}
