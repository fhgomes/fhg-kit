package io.github.fhgomes.fhgkit.llm.ledger;

import io.github.fhgomes.fhgkit.llm.InMemoryPriceTable;
import io.github.fhgomes.fhgkit.llm.ModelPrice;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Reads the ledger's price catalogue ({@code GET api/integration/v1/prices}) into an {@link InMemoryPriceTable}.
 *
 * <p>Takes ids, strings and numbers only and ignores every field it does not know. The first bad row refuses the
 * whole document. Messages name the model id or field at fault, never a value taken from the body.
 */
final class PriceCatalogueJson {

    static final String SOURCE = "ai-ledger";

    private static final int MAX_ID_LENGTH = 128;
    private static final int MAX_ALIASES = 20;
    private static final int MAX_PRICES = 5000;
    private static final int MAX_CURRENCY_LENGTH = 8;
    private static final BigDecimal MAX_RATE = new BigDecimal("10000");

    private PriceCatalogueJson() {
    }

    /** @throws IllegalArgumentException when the body is not valid JSON or not a valid catalogue */
    static InMemoryPriceTable parse(String body) {
        if (!(UsageEventJson.readDocument(body) instanceof Map<?, ?> root)) {
            throw new IllegalArgumentException("prices answer is not a JSON object");
        }
        String currency = text(root, "currency", "prices answer");
        if (currency.length() > MAX_CURRENCY_LENGTH) {
            throw new IllegalArgumentException("prices answer 'currency' is too long");
        }
        LocalDate asOf;
        try {
            asOf = LocalDate.parse(text(root, "asOf", "prices answer"));
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("prices answer 'asOf' is not a date");
        }
        if (!(root.get("prices") instanceof List<?> rows)) {
            throw new IllegalArgumentException("prices answer 'prices' is missing or not an array");
        }
        if (rows.size() > MAX_PRICES) {
            throw new IllegalArgumentException("prices answer has more than " + MAX_PRICES + " rows");
        }
        List<ModelPrice> prices = new ArrayList<>(rows.size());
        for (Object row : rows) {
            prices.add(price(row));
        }
        return new InMemoryPriceTable(prices, currency, SOURCE, asOf);
    }

    private static ModelPrice price(@Nullable Object row) {
        if (!(row instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("prices answer has a row that is not an object");
        }
        String id = text(map, "id", "a price row");
        if (id.length() > MAX_ID_LENGTH) {
            throw new IllegalArgumentException("a price row has an id longer than " + MAX_ID_LENGTH);
        }
        Set<String> aliases = new HashSet<>();
        if (map.get("aliases") instanceof List<?> list) {
            if (list.size() > MAX_ALIASES) {
                throw new IllegalArgumentException("price row '" + id + "' has more than " + MAX_ALIASES + " aliases");
            }
            for (Object alias : list) {
                if (!(alias instanceof String a) || a.isBlank() || a.length() > MAX_ID_LENGTH) {
                    throw new IllegalArgumentException("price row '" + id + "' has a bad alias");
                }
                aliases.add(a);
            }
        } else if (map.get("aliases") != null) {
            throw new IllegalArgumentException("price row '" + id + "' has aliases that are not an array");
        }
        return new ModelPrice(id, aliases, rate(map, "inputPerMtok", id, true), rate(map, "outputPerMtok", id, true),
                null, rate(map, "cacheReadPerMtok", id, false), rate(map, "cacheWritePerMtok", id, false));
    }

    /** A rate is a plain decimal string (the contract) or a JSON number; negative, over the cap or other = refused. */
    private static @Nullable BigDecimal rate(Map<?, ?> map, String name, String id, boolean required) {
        Object value = map.get(name);
        if (value == null && !required) {
            return null;
        }
        BigDecimal rate = null;
        if (value instanceof BigDecimal number) {
            rate = number;
        } else if (value instanceof String text && text.length() <= 20 && text.matches("\\d+(\\.\\d+)?")) {
            rate = new BigDecimal(text);
        }
        if (rate == null || rate.signum() < 0 || rate.compareTo(MAX_RATE) > 0) {
            throw new IllegalArgumentException("price row '" + id + "' has a missing or invalid '" + name + "'");
        }
        return rate;
    }

    private static String text(Map<?, ?> map, String name, String where) {
        if (!(map.get(name) instanceof String value) || value.isBlank()) {
            throw new IllegalArgumentException(where + " has a missing or blank '" + name + "'");
        }
        return value.trim();
    }
}
