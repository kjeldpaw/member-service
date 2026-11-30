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
}
