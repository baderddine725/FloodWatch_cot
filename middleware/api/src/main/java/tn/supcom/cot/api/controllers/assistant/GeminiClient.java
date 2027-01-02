/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : GeminiClient.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.assistant;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.json.JsonValue;
import tn.supcom.cot.api.controllers.managers.AppConfig;

import java.io.StringReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.stream.Collectors;

/**
 * API Gemini de Google (méthode {@code models.generateContent}, version stable {@code v1}), sans bibliothèque.
 * La clé {@code GEMINI_API_KEY} vient de l'environnement du serveur, voyage dans un en-tête et n'est jamais journalisée.
 */
@ApplicationScoped
public class GeminiClient implements LlmClient {
    /** Réflexion du modèle comprise : large pour quelques phrases, mais borné. */
    private static final int MAX_OUTPUT_TOKENS = 1000;

    private final String url;
    private final String key;
    private final String model;
    private final Duration timeout;
    private volatile HttpClient http;

    /** Configuration du serveur. La page abandonne après 20 s : l'appel doit échouer avant. */
    public GeminiClient() {
        this(AppConfig.get("gemini.url", "https://generativelanguage.googleapis.com/v1"), AppConfig.get("gemini.api.key", ""),
                AppConfig.get("gemini.model", "gemini-3.5-flash-lite"), Duration.ofSeconds(8));
    }

    GeminiClient(String url, String key, String model, Duration timeout) {
        this.url = url;
        this.key = key;
        this.model = model;
        this.timeout = timeout;
    }

    @Override
    public boolean configured() {
        return !key.isEmpty();
    }

    @Override
    public String model() {
        return model;
    }

    @Override
    public String write(String instructions, String data) throws LlmException {
        var body = Json.createObjectBuilder()
                .add("systemInstruction", content(instructions))
                .add("contents", Json.createArrayBuilder().add(content(data).add("role", "user")))
                .add("generationConfig", Json.createObjectBuilder().add("maxOutputTokens", MAX_OUTPUT_TOKENS))
                .build().toString();
        HttpResponse<String> response;
        try {
            if (http == null) http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
            response = http.send(HttpRequest.newBuilder(URI.create(url + "/models/" + model + ":generateContent")).timeout(timeout)
                    .header("Content-Type", "application/json").header("x-goog-api-key", key)
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("interrupted");
        } catch (HttpTimeoutException e) {
            throw new LlmException("timeout");
        } catch (Exception e) { // réseau, ou adresse, modèle ou clé mal formés : le message pourrait les contenir
            throw new LlmException("unreachable: " + e.getClass().getSimpleName());
        }
        if (response.statusCode() != 200) throw new LlmException("http " + response.statusCode());
        try (var reader = Json.createReader(new StringReader(response.body()))) {
            return text(reader.readObject());
        } catch (RuntimeException e) {
            throw new LlmException("unreadable answer");
        }
    }

    private static jakarta.json.JsonObjectBuilder content(String text) {
        return Json.createObjectBuilder().add("parts", Json.createArrayBuilder().add(Json.createObjectBuilder().add("text", text)));
    }

    /** Texte de la première réponse, seulement si le modèle l'a terminée. */
    private static String text(JsonObject answer) throws LlmException {
        var candidates = answer.getJsonArray("candidates");
        if (candidates == null || candidates.isEmpty()) throw new LlmException("blocked");
        var first = candidates.getJsonObject(0);
        String end = first.getString("finishReason", "none");
        if (!"STOP".equals(end)) throw new LlmException("unfinished: " + end);
        return first.getJsonObject("content").getJsonArray("parts").stream().map(JsonValue::asJsonObject)
                .filter(p -> !p.getBoolean("thought", false)).map(p -> p.getString("text", "")).collect(Collectors.joining());
    }
}
