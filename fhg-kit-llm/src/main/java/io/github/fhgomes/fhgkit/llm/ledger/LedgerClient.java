package io.github.fhgomes.fhgkit.llm.ledger;

import io.github.fhgomes.fhgkit.llm.AiUsageEvent;
import io.github.fhgomes.fhgkit.llm.InMemoryPriceTable;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

/**
 * Sends {@link AiUsageEvent}s to an AI usage ledger ({@code POST api/integration/v1/usage-events}, bearer API key).
 *
 * <p>One call, one request: <b>no retry inside</b>. The caller owns the cursor over its event source, sends a batch,
 * and moves the cursor only when {@link #send} returns; after a {@link LedgerClientException} it sends the same
 * batch again later. The ledger de-duplicates by event id, so a repeated batch is reported as
 * {@link SendResult#duplicates()} rather than stored twice.
 *
 * <p>Thread-safe; create one per ledger and reuse it. The API key is only ever put in the {@code Authorization}
 * header, never in a message, a log line or {@code toString()}.
 */
public final class LedgerClient {

    /** The ledger's batch limit; larger batches are refused locally with {@link IllegalArgumentException}. */
    public static final int MAX_BATCH_SIZE = 500;

    /** Ingest path, resolved against {@link LedgerClientConfig#baseUri()}. */
    static final String INGEST_PATH = "api/integration/v1/usage-events";

    /** Quality-signals path, resolved against {@link LedgerClientConfig#baseUri()}. */
    static final String QUALITY_PATH = "api/integration/v1/quality-signals";

    /** Prices path, resolved against {@link LedgerClientConfig#baseUri()}. */
    static final String PRICES_PATH = "api/integration/v1/prices";

    /** Largest prices answer read, in bytes; a longer body is refused without being parsed. */
    static final int MAX_PRICES_BYTES = 1 << 20;

    private final URI endpoint;
    private final URI qualityEndpoint;
    private final URI pricesEndpoint;
    private final String authorization;
    private final LedgerClientConfig config;
    private final HttpClient http;

    /** Creates a client for the given ledger. */
    public LedgerClient(LedgerClientConfig config) {
        this.config = Objects.requireNonNull(config, "config");
        this.endpoint = config.baseUri().resolve(INGEST_PATH);
        this.qualityEndpoint = config.baseUri().resolve(QUALITY_PATH);
        this.pricesEndpoint = config.baseUri().resolve(PRICES_PATH);
        this.authorization = "Bearer " + config.apiKey();
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(config.timeout())
                .build();
    }

    /**
     * Sends one batch.
     *
     * @param events between 1 and {@value #MAX_BATCH_SIZE} events; an empty list sends nothing and returns a result
     *               with {@code httpStatus} 0
     * @return what the ledger accepted, ignored as duplicates, and rejected
     * @throws IllegalArgumentException when the batch has more than {@value #MAX_BATCH_SIZE} events
     * @throws LedgerClientException    on a transport error, a timeout, a non-2xx answer (the status is in the
     *                                  message and in {@link LedgerClientException#httpStatus()}) or an unreadable
     *                                  2xx body
     */
    public SendResult send(List<AiUsageEvent> events) {
        Objects.requireNonNull(events, "events");
        if (events.size() > MAX_BATCH_SIZE) {
            throw new IllegalArgumentException(
                    "batch has " + events.size() + " events, the maximum is " + MAX_BATCH_SIZE);
        }
        if (events.isEmpty()) {
            return SendResult.nothingSent();
        }
        return post(endpoint, UsageEventJson.write(events));
    }

    /**
     * Sends one batch of quality signals ({@code POST api/integration/v1/quality-signals}); same transport, timeout,
     * authentication, no-retry and error rules as {@link #send}. The ledger de-duplicates by signal id.
     *
     * @param signals between 1 and {@value #MAX_BATCH_SIZE} signals; an empty list sends nothing and returns a
     *                result with {@code httpStatus} 0
     * @return what the ledger accepted, ignored as duplicates, and rejected
     * @throws IllegalArgumentException when the batch has more than {@value #MAX_BATCH_SIZE} signals
     * @throws LedgerClientException    as for {@link #send}
     */
    public SendResult sendQualitySignals(List<QualitySignal> signals) {
        Objects.requireNonNull(signals, "signals");
        if (signals.size() > MAX_BATCH_SIZE) {
            throw new IllegalArgumentException(
                    "batch has " + signals.size() + " signals, the maximum is " + MAX_BATCH_SIZE);
        }
        if (signals.isEmpty()) {
            return SendResult.nothingSent();
        }
        return post(qualityEndpoint, QualitySignalJson.write(signals));
    }

    /**
     * Reads the ledger's price catalogue ({@code GET api/integration/v1/prices}, same bearer key). One call, no retry.
     *
     * <p>The answer is external data: it is read up to {@value #MAX_PRICES_BYTES} bytes, values are taken only as ids,
     * strings and numbers, unknown fields are ignored, and the body is never put in a message or a log. A single bad
     * row (blank or over-long id, too many aliases, a missing, negative or non-numeric rate, a name used by two
     * models) refuses the whole answer, so a caller never works with a half-read catalogue.
     *
     * @return the catalogue as an {@link InMemoryPriceTable}, sourced {@code "ai-ledger"}
     * @throws LedgerClientException on a transport error, a timeout, any status other than 200, an oversized body or
     *                               a body that is not a valid catalogue
     */
    public InMemoryPriceTable fetchPrices() {
        HttpRequest request = HttpRequest.newBuilder(pricesEndpoint)
                .timeout(config.timeout())
                .header("Authorization", authorization)
                .header("Accept", "application/json")
                .GET()
                .build();
        HttpResponse<InputStream> response = execute(request, HttpResponse.BodyHandlers.ofInputStream());
        int status = response.statusCode();
        try (InputStream in = response.body()) {
            if (status != 200) {
                throw new LedgerClientException("ledger answered HTTP " + status, status);
            }
            byte[] bytes = in.readNBytes(MAX_PRICES_BYTES + 1);
            if (bytes.length > MAX_PRICES_BYTES) {
                throw new LedgerClientException("ledger prices answer is larger than " + MAX_PRICES_BYTES + " bytes",
                        status);
            }
            return PriceCatalogueJson.parse(new String(bytes, StandardCharsets.UTF_8));
        } catch (IllegalArgumentException ex) {
            throw new LedgerClientException("ledger answered HTTP " + status + " with an unreadable prices body", ex);
        } catch (IOException ex) {
            throw new LedgerClientException("ledger prices body failed: " + ex.getClass().getSimpleName(), ex);
        }
    }

    private SendResult post(URI target, String json) {
        HttpRequest request = HttpRequest.newBuilder(target)
                .timeout(config.timeout())
                .header("Authorization", authorization)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = execute(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        int status = response.statusCode();
        if (status < 200 || status > 299) {
            throw new LedgerClientException("ledger answered HTTP " + status, status);
        }
        try {
            return UsageEventJson.parseResponse(status, response.body());
        } catch (IllegalArgumentException ex) {
            throw new LedgerClientException("ledger answered HTTP " + status + " with an unreadable body", ex);
        }
    }

    private <T> HttpResponse<T> execute(HttpRequest request, HttpResponse.BodyHandler<T> handler) {
        try {
            return http.send(request, handler);
        } catch (HttpTimeoutException ex) {
            throw new LedgerClientException("ledger request timed out after " + config.timeout(), ex);
        } catch (IOException ex) {
            throw new LedgerClientException("ledger request failed: " + ex.getClass().getSimpleName(), ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new LedgerClientException("ledger request interrupted", ex);
        }
    }

    @Override
    public String toString() {
        return "LedgerClient[" + endpoint + "]";
    }
}
