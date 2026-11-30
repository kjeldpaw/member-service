package dk.wandyhwarang.repository;

import dk.wandyhwarang.entity.ExternalExaminerEntity;
import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.quarkus.panache.common.Sort;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.UUID;

@ApplicationScoped
public class ExternalExaminerRepository implements PanacheRepositoryBase<ExternalExaminerEntity, UUID> {

    /**
     * All External Examiners, ordered by last name and then first name.
     */
    public Uni<List<ExternalExaminerEntity>> findAllByName() {
        return findAll(Sort.by("lastName").and("firstName").and("id")).list();
    }

    /**
     * Finds the External Examiners whose first name, last name or full name contains the text, ignoring case,
     * ordered by last name and then first name, and at most the given number of them.
     */
    public Uni<List<ExternalExaminerEntity>> searchByName(String text, int limit) {
        return find(NameSearch.NAME_CONTAINS,
                Sort.by("lastName").and("firstName").and("id"),
                NameSearch.containing(text))
                .range(0, limit - 1)
                .list();
    }
}
