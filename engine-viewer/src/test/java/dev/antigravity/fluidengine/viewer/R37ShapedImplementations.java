package dev.antigravity.fluidengine.viewer;

import android.content.Context;
import android.net.Uri;
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent;
import kotlin.coroutines.Continuation;

/**
 * R38 · Le implementazioni «della R37»: scritte in Java contro le interfacce come erano nella R37, senza i membri nuovi della
 * R38 ({@code FluidViewerExtension.recognizedText}, {@code FluidPdfTextProvider.open} col descrittore). Compilano solo se
 * quei membri sono metodi di serie della JVM ({@code default}): è la stessa condizione per cui una classe Kotlin compilata
 * contro la R37 (senza {@code -jvm-default}, che il repo non imposta) continua a caricarsi e a funzionare con la R38. Le usa
 * {@code R38ViewerCompatTest}.
 */
public final class R37ShapedImplementations {
  private R37ShapedImplementations() {}

  /** Un'estensione della R37: aggiunge niente, e non sa del testo riconosciuto. */
  public static final class Extension implements FluidViewerExtension {
    @Override public String getId() { return "r37-java"; }

    @Override
    public FluidViewerContent decorate(Context context, FluidViewerFile file, FluidViewerContent content) {
      return content;
    }
  }

  /** Un fornitore del testo dei PDF della R37: solo l'indirizzo, che qui non apre niente. */
  public static final class PdfProvider implements FluidPdfTextProvider {
    @Override
    public Object open(Context context, Uri uri, String password, Continuation<? super FluidPdfTextSource> continuation) {
      return null;
    }
  }
}
