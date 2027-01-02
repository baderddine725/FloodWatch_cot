/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end (tests)
 *  Fichier   : GeminiClientTest.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.assistant;

import com.sun.net.httpserver.HttpServer;
import jakarta.json.Json;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.io.StringReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

import static org.junit.jupiter.api.Assertions.*;

/** Client Gemini face à un faux serveur local : aucun appel ne sort de la machine. */
class GeminiClientTest {
    private static final String KEY = "cle-secrete";
    private final ExecutorService threads = Executors.newCachedThreadPool();
    private HttpServer server;
    private String url;
    private volatile int status = 200;
    private volatile String answer = "";
    private volatile long delayMs;
    private volatile String path;
    private volatile String sentKey;
    private volatile String sentBody;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(threads);
        server.createContext("/", x -> {
            path = x.getRequestURI().toString();
            sentKey = x.getRequestHeaders().getFirst("x-goog-api-key");
            sentBody = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            try {
                Thread.sleep(delayMs);
            } catch (InterruptedException e) {
                return;
            }
            byte[] body = answer.getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(status, body.length);
            x.getResponseBody().write(body);
            x.close();
        });
        server.start();
        url = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    @AfterEach
    void stop() {
        server.stop(0);
        threads.shutdownNow();
    }

    private GeminiClient client() {
        return new GeminiClient(url, KEY, "gemini-3.5-flash-lite", Duration.ofMillis(700));
    }

    private String failure(GeminiClient c) {
        return assertThrows(LlmClient.LlmException.class, () -> c.write("consignes", "données")).getMessage();
    }

    @Test
    void sendsTheDocumentedRequestAndReadsTheText() throws Exception {
        answer = """
                {"candidates": [{"content": {"role": "model", "parts": [{"text": "je réfléchis", "thought": true},
                 {"text": "Niveau "}, {"text": "élevé."}]}, "finishReason": "STOP"}]}""";
        assertEquals("Niveau élevé.", client().write("consignes « fixes »", "{\"a\":1}"));
        assertEquals("/v1/models/gemini-3.5-flash-lite:generateContent", path);
        assertEquals(KEY, sentKey);
        try (var r = Json.createReader(new StringReader(sentBody))) {
            var o = r.readObject();
            assertEquals("consignes « fixes »", o.getValue("/systemInstruction/parts/0/text").toString().replace("\"", ""));
            assertEquals("user", o.getJsonArray("contents").getJsonObject(0).getString("role"));
            assertEquals("{\"a\":1}", o.getJsonArray("contents").getJsonObject(0).getJsonArray("parts").getJsonObject(0).getString("text"));
            assertTrue(o.getJsonObject("generationConfig").getInt("maxOutputTokens") > 0);
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "400 | {\"error\": {\"message\": \"API key not valid\"}} | http 400",
            "429 | {} | http 429",
            "503 | indisponible | http 503",
            "200 | pas du json | unreadable answer",
            "200 | {\"candidates\": [{\"finishReason\": \"STOP\"}]} | unreadable answer",
            "200 | {\"promptFeedback\": {\"blockReason\": \"SAFETY\"}} | blocked",
            "200 | {\"candidates\": [{\"content\": {\"parts\": [{\"text\": \"Niveau\"}]}, \"finishReason\": \"MAX_TOKENS\"}]} | unfinished: MAX_TOKENS"})
    void failuresAreNamed(int code, String body, String reason) {
        status = code;
        answer = body;
        assertEquals(reason, failure(client()));
    }

    @Test
    void slowOrUnreachableServiceFailsQuicklyWithoutLeakingTheKey() {
        delayMs = 3000;
        long start = System.nanoTime();
        assertEquals("timeout", failure(client()));
        assertTrue(System.nanoTime() - start < 2_500_000_000L);
        server.stop(0);
        for (var c : new GeminiClient[]{client(), new GeminiClient("adresse invalide", KEY, "m", Duration.ofSeconds(1)),
                new GeminiClient(url, KEY + "\n", "m", Duration.ofSeconds(1))}) {
            String reason = failure(c);
            assertTrue(reason.startsWith("unreachable: "), reason);
            assertFalse(reason.contains(KEY));
        }
    }

    @Test
    void withoutKeyTheClientIsNotConfigured() {
        assertTrue(client().configured());
        assertFalse(new GeminiClient(url, "", "m", Duration.ofSeconds(1)).configured());
    }
}
