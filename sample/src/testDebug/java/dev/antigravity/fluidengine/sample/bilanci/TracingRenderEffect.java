package dev.antigravity.fluidengine.sample.bilanci;

import android.graphics.RenderEffect;
import java.util.ArrayList;
import java.util.List;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowNativeRenderEffect;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

/**
 * R4 · Come {@link CountingRenderEffect}, e in più dice chi crea ogni filtro: i primi chiamanti dell'engine o di Compose
 * (fuori dai bilanci), per le note di {@code WidgetSwipeBalanceTest}. Il conto dei filtri resta quello di
 * {@link GlassFactoryCounters}.
 */
@Implements(value = RenderEffect.class, minSdk = 31, isInAndroidSdk = false, callNativeMethodsByDefault = true)
public class TracingRenderEffect extends ShadowNativeRenderEffect {

  /** I chiamanti dei filtri nati dall'ultima {@link #take()}. */
  private static final List<String> born = new ArrayList<>();

  @RealObject private RenderEffect effect;

  @Implementation
  protected void __constructor__(long nativeRenderEffect) {
    GlassFactoryCounters.renderEffectCreated();
    if (GlassFactoryCounters.INSTANCE.getActive()) {
      synchronized (born) {
        if (born.size() < 64) born.add(origin());
      }
    }
    Shadow.invokeConstructor(RenderEffect.class, effect, ClassParameter.from(long.class, nativeRenderEffect));
  }

  /** I chiamanti dei filtri nati dall'ultima chiamata. */
  public static List<String> take() {
    synchronized (born) {
      List<String> taken = new ArrayList<>(born);
      born.clear();
      return taken;
    }
  }

  private static String origin() {
    StackTraceElement[] frames = new Throwable().getStackTrace();
    StringBuilder out = new StringBuilder();
    int kept = 0;
    for (StackTraceElement frame : frames) {
      String type = frame.getClassName();
      boolean ours = type.startsWith("dev.antigravity.") && !type.contains(".bilanci.");
      if (!ours && !type.startsWith("androidx.compose.")) continue;
      if (kept > 0) out.append(" < ");
      out.append(type.substring(type.lastIndexOf('.') + 1)).append('.').append(frame.getMethodName()).append(':').append(frame.getLineNumber());
      if (++kept == 4) break;
    }
    return kept == 0 ? "?" : out.toString();
  }
}
