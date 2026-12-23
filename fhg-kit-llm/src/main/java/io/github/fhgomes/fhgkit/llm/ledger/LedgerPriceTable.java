package io.github.fhgomes.fhgkit.llm.ledger;

import io.github.fhgomes.fhgkit.llm.InMemoryPriceTable;
import io.github.fhgomes.fhgkit.llm.ModelPrice;
import io.github.fhgomes.fhgkit.llm.ModelRef;
import io.github.fhgomes.fhgkit.llm.PriceTable;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * A {@link PriceTable} that reads its prices from the ledger's catalogue and keeps a fallback behind it.
 *
 * <p>Lookup answers from the last catalogue {@link #refresh()} loaded, and from the fallback for a model the
 * catalogue does not know or before any refresh succeeded. A lookup never calls the ledger and never throws because
 * of it. {@link #refresh()} is the only call that touches the network: a failed one throws
 * {@link LedgerClientException} and leaves the last good catalogue in place, so the caller (a scheduler) decides how to
 * report it. Calling {@code refresh()} on a schedule is the caller's job; the kit starts no thread.
 *
 * <p>{@link #currency()}, {@link #source()} and {@link #asOf()} describe the table in use: the catalogue's once one
 * is loaded, the fallback's before. Thread-safe.
 */
public final class LedgerPriceTable implements PriceTable {

    private final LedgerClient client;
    private final PriceTable fallback;
    private volatile @Nullable InMemoryPriceTable ledger;

    /** Creates the table; nothing is fetched until {@link #refresh()}. */
    public LedgerPriceTable(LedgerClient client, PriceTable fallback) {
        this.client = Objects.requireNonNull(client, "client");
        this.fallback = Objects.requireNonNull(fallback, "fallback");
    }

    /**
     * Fetches the catalogue and, only if it is valid, replaces the one in use.
     *
     * @return the number of models in the catalogue now in use
     * @throws LedgerClientException as for {@link LedgerClient#fetchPrices()}; the previous catalogue stays
     */
    public synchronized int refresh() {
        InMemoryPriceTable fetched = client.fetchPrices();
        this.ledger = fetched;
        return fetched.size();
    }

    /** True once a refresh has succeeded (lookups may then be answered by the ledger). */
    public boolean loaded() {
        return ledger != null;
    }

    @Override
    public Optional<ModelPrice> lookup(ModelRef model) {
        InMemoryPriceTable current = ledger;
        if (current != null) {
            Optional<ModelPrice> found = current.lookup(model);
            if (found.isPresent()) {
                return found;
            }
        }
        return fallback.lookup(model);
    }

    @Override
    public String currency() {
        InMemoryPriceTable current = ledger;
        return current != null ? current.currency() : fallback.currency();
    }

    @Override
    public String source() {
        InMemoryPriceTable current = ledger;
        return current != null ? current.source() : fallback.source();
    }

    @Override
    public LocalDate asOf() {
        InMemoryPriceTable current = ledger;
        return current != null ? current.asOf() : fallback.asOf();
    }

    @Override
    public String toString() {
        InMemoryPriceTable current = ledger;
        return "LedgerPriceTable[" + (current != null ? current.size() + " ledger models" : "not loaded")
                + ", fallback " + fallback.source() + "]";
    }
}
