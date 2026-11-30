package dk.wandyhwarang.repository;

import dk.wandyhwarang.entity.ExternalExaminerEntity;
import dk.wandyhwarang.entity.GraduationEntity;
import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.UUID;

@ApplicationScoped
public class GraduationRepository implements PanacheRepositoryBase<GraduationEntity, UUID> {

    /**
     * Whether the External Examiner is an Examiner on any Graduation.
     */
    public Uni<Boolean> isExaminedBy(ExternalExaminerEntity examiner) {
        return find("select g from GraduationEntity g join g.externalExaminers e where e = ?1", examiner)
                .firstResult()
                .map(graduation -> graduation != null);
    }
}
