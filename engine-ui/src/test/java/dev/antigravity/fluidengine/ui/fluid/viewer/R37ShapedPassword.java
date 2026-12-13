package dev.antigravity.fluidengine.ui.fluid.viewer;

import kotlin.coroutines.Continuation;

/**
 * R38 · E-127 · Un documento con la password «della R37», scritto in Java senza {@code encrypted}: compila solo se il membro
 * nuovo è un metodo di serie della JVM, la condizione per cui una sorgente compilata contro la R37 continua a funzionare.
 * Lo usa {@code R38E127EncryptedTest}.
 */
public final class R37ShapedPassword implements FluidPagePassword {
  private boolean locked;

  public R37ShapedPassword(boolean locked) { this.locked = locked; }

  @Override public boolean getLocked() { return locked; }

  @Override
  public Object unlock(String password, Continuation<? super Boolean> continuation) {
    locked = false;
    return Boolean.TRUE;
  }
}
