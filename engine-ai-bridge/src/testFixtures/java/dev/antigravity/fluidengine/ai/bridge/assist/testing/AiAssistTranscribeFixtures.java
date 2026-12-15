package dev.antigravity.fluidengine.ai.bridge.assist.testing;

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeAudio;
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeCapabilities;
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeRequest;
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeWire;
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionStatus;
import kotlinx.serialization.json.JsonObject;

/** Il JSON di assist_transcribe nelle prove delle app, con lo stesso formato usato dal ponte. */
public final class AiAssistTranscribeFixtures {
  private AiAssistTranscribeFixtures() {}

  public static JsonObject request(AiAssistTranscribeRequest request, AiAssistTranscribeAudio audio) {
    return AiAssistTranscribeWire.INSTANCE.request(request, audio);
  }

  public static JsonObject capabilities(AiAssistTranscribeCapabilities capabilities) {
    return AiAssistTranscribeWire.INSTANCE.capabilities(capabilities);
  }

  public static JsonObject status(AiAssistTranscriptionStatus status) {
    return status(status, null);
  }

  /** Per un risultato disponibile, passare anche il riferimento come nel blocco result del ponte. */
  public static JsonObject status(AiAssistTranscriptionStatus status, JsonObject result) {
    return AiAssistTranscribeWire.INSTANCE.status(status, result);
  }
}
