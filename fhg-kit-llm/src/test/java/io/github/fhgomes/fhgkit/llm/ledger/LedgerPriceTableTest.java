package io.github.fhgomes.fhgkit.llm.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import io.github.fhgomes.fhgkit.llm.InMemoryPriceTable;
import io.github.fhgomes.fhgkit.llm.ModelPrice;
import io.github.fhgomes.fhgkit.llm.ModelRef;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Client fetchPrices and LedgerPriceTable against the JDK's HttpServer on loopback. */
class LedgerPriceTableTest {

    private static final String KEY = "ail_test_not-a-real-secret";
    private static final ModelRef OPUS = new ModelRef("anthropic", "claude-opus-5-6");
    private static final ModelRef OLD = new ModelRef("anthropic", "old-model");
    private static final ModelRef UNKNOWN = new ModelRef("anthropic", "nobody-knows");

    private static final String CATALOGUE = """
            {"currency":"USD","asOf":"2026-12-23","future":{"x":[1,2]},"prices":[
              {"id":"claude-opus-5-6","aliases":["Opus-5.6"],"inputPerMtok":"4.00","outputPerMtok":"20.00",
               "cacheReadPerMtok":"0.20","cacheWritePerMtok":"5.00","extra":true},
              {"id":"plain","aliases":[],"inputPerMtok":"1","outputPerMtok":2.5,
               "cacheReadPerMtok":null,"cacheWritePerMtok":null}]}""";

    private final List<String> paths = new CopyOnWriteArrayList<>();
    private final List<String> auths = new CopyOnWriteArrayList<>();
    private final AtomicInteger status = new AtomicInteger(200);
    private final AtomicReference<byte[]> body = new AtomicReference<>(new byte[0]);
    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    private LedgerClient client(Duration timeout, long delayMillis) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                paths.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath());
                auths.add(exchange.getRequestHeaders().getFirst("Authorization"));
                if (delayMillis > 0) {
                    try {
                        Thread.sleep(delayMillis);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    }
                }
                byte[] bytes = body.get();
                exchange.sendResponseHeaders(status.get(), bytes.length == 0 ? -1 : bytes.length);
                if (bytes.length > 0) {
                    exchange.getResponseBody().write(bytes);
                }
            }
        });
        server.start();
        var base = URI.create("http://localhost:" + server.getAddress().getPort() + "/ai-ledger/");
        return new LedgerClient(new LedgerClientConfig(base, KEY, timeout));
    }

    private LedgerClient client() throws IOException {
        return client(Duration.ofSeconds(5), 0);
    }

    private void answer(int httpStatus, String text) {
        status.set(httpStatus);
        body.set(text.getBytes(StandardCharsets.UTF_8));
    }

    private static InMemoryPriceTable fallback() {
        return new InMemoryPriceTable(List.of(
                ModelPrice.of("old-model", new BigDecimal("9"), new BigDecimal("90")),
                ModelPrice.of("claude-opus-5-6", new BigDecimal("15"), new BigDecimal("75"))),
                "USD", "yml", LocalDate.parse("2026-10-01"));
    }

    @Test
    @DisplayName("should GET the prices path with the bearer key and read ids, aliases, rates and cache rates")
    void shouldFetchCatalogue() throws IOException {
        answer(200, CATALOGUE);

        InMemoryPriceTable table = client().fetchPrices();

        assertThat(paths).containsExactly("GET /ai-ledger/api/integration/v1/prices");
        assertThat(auths).containsExactly("Bearer " + KEY);
        assertThat(table.size()).isEqualTo(2);
        assertThat(table.currency()).isEqualTo("USD");
        assertThat(table.source()).isEqualTo("ai-ledger");
        assertThat(table.asOf()).isEqualTo(LocalDate.parse("2026-12-23"));
        ModelPrice opus = table.lookup(new ModelRef("anthropic", "OPUS-5.6")).orElseThrow();
        assertThat(opus.id()).isEqualTo("claude-opus-5-6");
        assertThat(opus.inputPerMtok()).isEqualByComparingTo("4.00");
        assertThat(opus.outputPerMtok()).isEqualByComparingTo("20.00");
        assertThat(opus.cacheReadPerMtok()).isEqualByComparingTo("0.20");
        assertThat(opus.cacheWritePerMtok()).isEqualByComparingTo("5.00");
        ModelPrice plain = table.lookup(new ModelRef("x", "plain")).orElseThrow();
        assertThat(plain.outputPerMtok()).isEqualByComparingTo("2.5");
        assertThat(plain.cacheReadPerMtok()).isNull();
    }

    @Test
    @DisplayName("should report a non-200 as LedgerClientException with the status, not the body")
    void shouldReportNon200() throws IOException {
        answer(503, "secret-body-marker");

        assertThatThrownBy(() -> client().fetchPrices())
                .isInstanceOfSatisfying(LedgerClientException.class, ex -> {
                    assertThat(ex.httpStatus()).isEqualTo(503);
                    assertThat(ex.getMessage()).doesNotContain("secret-body-marker");
                });
        answer(204, "");
        assertThatThrownBy(() -> client().fetchPrices()).isInstanceOf(LedgerClientException.class);
    }

    @Test
    @DisplayName("should report a timeout")
    void shouldReportTimeout() throws IOException {
        answer(200, CATALOGUE);
        var slow = client(Duration.ofMillis(200), 1500);

        assertThatThrownBy(slow::fetchPrices).isInstanceOf(LedgerClientException.class)
                .hasMessageContaining("timed out");
    }

    @Test
    @DisplayName("should refuse a body over the size bound without parsing it")
    void shouldRefuseOversizedBody() throws IOException {
        answer(200, "{\"currency\":\"USD\",\"asOf\":\"2026-12-23\",\"prices\":[],\"pad\":\""
                + "x".repeat(LedgerClient.MAX_PRICES_BYTES) + "\"}");

        assertThatThrownBy(() -> client().fetchPrices()).isInstanceOf(LedgerClientException.class)
                .hasMessageContaining("larger than");
    }

    @Test
    @DisplayName("should refuse the whole answer on malformed JSON or any bad row, without echoing values")
    void shouldRefuseBadAnswers() throws IOException {
        var client = client();
        String head = "{\"currency\":\"USD\",\"asOf\":\"2026-12-23\",\"prices\":[";
        List<String> bad = List.of(
                "not json",
                "[]",
                head + "{\"id\":\"a\",\"inputPerMtok\":\"1\",\"outputPerMtok\":\"2\"},{\"id\":\"\",\"inputPerMtok\":\"1\",\"outputPerMtok\":\"2\"}]}",
                head + "{\"id\":\"a\",\"inputPerMtok\":\"-1\",\"outputPerMtok\":\"2\"}]}",
                head + "{\"id\":\"a\",\"inputPerMtok\":\"1e3\",\"outputPerMtok\":\"2\"}]}",
                head + "{\"id\":\"a\",\"inputPerMtok\":\"1\"}]}",
                head + "{\"id\":\"a\",\"inputPerMtok\":\"20000\",\"outputPerMtok\":\"2\"}]}",
                head + "{\"id\":\"a\",\"inputPerMtok\":\"1\",\"outputPerMtok\":\"2\",\"cacheReadPerMtok\":\"x\"}]}",
                head + "{\"id\":\"a\",\"inputPerMtok\":\"1\",\"outputPerMtok\":\"2\"},{\"id\":\"A\",\"inputPerMtok\":\"1\",\"outputPerMtok\":\"2\"}]}",
                head + "{\"id\":\"a\",\"aliases\":[\"b\",1],\"inputPerMtok\":\"1\",\"outputPerMtok\":\"2\"}]}",
                head + "\"row\"]}",
                "{\"currency\":\"USD\",\"asOf\":\"yesterday\",\"prices\":[]}",
                "{\"currency\":\"USD\",\"asOf\":\"2026-12-23\"}");
        for (String text : bad) {
            answer(200, text);
            assertThatThrownBy(client::fetchPrices).as(text).isInstanceOf(LedgerClientException.class)
                    .hasMessageContaining("unreadable prices body");
        }
    }

    @Test
    @DisplayName("should look up the ledger first, then the fallback, and not call the ledger on lookup")
    void shouldLookUpLedgerThenFallback() throws IOException {
        answer(200, CATALOGUE);
        var table = new LedgerPriceTable(client(), fallback());

        assertThat(table.loaded()).isFalse();
        assertThat(table.lookup(OPUS).orElseThrow().inputPerMtok()).isEqualByComparingTo("15");
        assertThat(table.source()).isEqualTo("yml");
        assertThat(paths).isEmpty();

        assertThat(table.refresh()).isEqualTo(2);

        assertThat(table.loaded()).isTrue();
        assertThat(table.lookup(OPUS).orElseThrow().inputPerMtok()).isEqualByComparingTo("4.00");
        assertThat(table.lookup(OLD).orElseThrow().inputPerMtok()).isEqualByComparingTo("9");
        assertThat(table.lookup(UNKNOWN)).isEmpty();
        assertThat(table.source()).isEqualTo("ai-ledger");
        assertThat(table.asOf()).isEqualTo(LocalDate.parse("2026-12-23"));
        assertThat(paths).hasSize(1);
    }

    @Test
    @DisplayName("should keep the last good table when a refresh fails, and report the failure to the caller")
    void shouldKeepLastGoodTableOnFailure() throws IOException {
        answer(200, CATALOGUE);
        var table = new LedgerPriceTable(client(), fallback());
        table.refresh();

        answer(500, "");
        assertThatThrownBy(table::refresh).isInstanceOf(LedgerClientException.class);
        answer(200, "{\"currency\":\"USD\",\"asOf\":\"2026-12-23\",\"prices\":[{\"id\":\"claude-opus-5-6\"}]}");
        assertThatThrownBy(table::refresh).isInstanceOf(LedgerClientException.class);

        assertThat(table.lookup(OPUS).orElseThrow().inputPerMtok()).isEqualByComparingTo("4.00");
        assertThat(table.loaded()).isTrue();
    }

    @Test
    @DisplayName("should answer from the fallback when the ledger is down at start, and pick the ledger up later")
    void shouldFallBackUntilTheLedgerAnswers() throws IOException {
        answer(500, "");
        var table = new LedgerPriceTable(client(), fallback());
        assertThatThrownBy(table::refresh).isInstanceOf(LedgerClientException.class);
        assertThat(table.lookup(OPUS).orElseThrow().inputPerMtok()).isEqualByComparingTo("15");

        answer(200, CATALOGUE);
        table.refresh();

        assertThat(table.lookup(OPUS).orElseThrow().inputPerMtok()).isEqualByComparingTo("4.00");
    }

    @Test
    @DisplayName("should stay consistent when lookups run during refreshes")
    void shouldBeThreadSafe() throws Exception {
        answer(200, CATALOGUE);
        var table = new LedgerPriceTable(client(), fallback());
        table.refresh();
        var failures = new AtomicInteger();
        Runnable reader = () -> {
            for (int i = 0; i < 2000; i++) {
                var price = table.lookup(OPUS);
                if (price.isEmpty() || price.get().inputPerMtok().compareTo(new BigDecimal("4")) != 0) {
                    failures.incrementAndGet();
                }
            }
        };
        var threads = List.of(new Thread(reader), new Thread(reader), new Thread(reader));
        threads.forEach(Thread::start);
        for (int i = 0; i < 20; i++) {
            table.refresh();
        }
        for (Thread t : threads) {
            t.join();
        }
        assertThat(failures).hasValue(0);
    }
}
