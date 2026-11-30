package dk.wandyhwarang.service;

import io.quarkus.hibernate.reactive.panache.Panache;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.function.Supplier;

/**
 * Runs work in a transaction of its own, for when the caller must know whether it committed, such as to undo a
 * change outside the database if it did not.
 */
@ApplicationScoped
public class Transactions {

    /**
     * Runs the work in a transaction on the current session, or a new one. The returned Uni completes only once the
     * transaction has committed, and fails if the work or the commit fails.
     */
    public <T> Uni<T> run(Supplier<Uni<T>> work) {
        return Panache.withTransaction(work);
    }
}
