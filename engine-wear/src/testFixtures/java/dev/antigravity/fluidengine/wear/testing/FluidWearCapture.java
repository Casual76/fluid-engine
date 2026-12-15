package dev.antigravity.fluidengine.wear.testing;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.View;
import android.view.Window;
import org.robolectric.shadows.ShadowLooper;

/** Scatti di prova sul polso in Robolectric con GraphicsMode.NATIVE. Solo nelle test fixture. */
public final class FluidWearCapture {
  private FluidWearCapture() {}

  /**
   * Dopo compose.waitForIdle(), sul thread principale di Robolectric, cattura la finestra già
   * disegnata. Ritaglia il quadrato centrale senza deformarlo, con gli angoli trasparenti.
   */
  public static Bitmap round(Window window) {
    View decor = window.getDecorView();
    int width = decor.getWidth();
    int height = decor.getHeight();
    int size = Math.min(width, height);
    if (size <= 0) throw new IllegalStateException("Finestra non ancora misurata");

    Bitmap frame = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
    try {
      int[] result = {-1};
      PixelCopy.request(window, frame, code -> result[0] = code, new Handler(Looper.getMainLooper()));
      // Il callback di PixelCopy passa dal looper della prova. Non lo blocchiamo aspettando un latch.
      ShadowLooper.idleMainLooper();
      if (result[0] != PixelCopy.SUCCESS) {
        throw new IllegalStateException("PixelCopy, esito " + result[0]);
      }
      Bitmap round = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
      Canvas canvas = new Canvas(round);
      canvas.translate((size - width) / 2f, (size - height) / 2f);
      Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
      paint.setShader(new BitmapShader(frame, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
      canvas.drawCircle(width / 2f, height / 2f, size / 2f, paint);
      return round;
    } finally {
      frame.recycle();
    }
  }
}
