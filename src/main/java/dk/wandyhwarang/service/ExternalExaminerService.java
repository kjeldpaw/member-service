package dk.wandyhwarang.service;

import dk.wandyhwarang.api.ExternalExaminer;
import dk.wandyhwarang.api.ExternalExaminerRequest;
import io.smallrye.mutiny.Uni;

import java.util.List;
import java.util.UUID;

/**
 * Manages External Examiners. Fails with {@link jakarta.ws.rs.NotFoundException} for an unknown id.
 */
public interface ExternalExaminerService {

    /**
     * All External Examiners, sorted by last name, then first name.
     */
    Uni<List<ExternalExaminer>> findAll();

    Uni<ExternalExaminer> findById(UUID id);

    Uni<ExternalExaminer> create(ExternalExaminerRequest request);

    /**
     * Replaces the External Examiner's name and affiliation with the request's.
     */
    Uni<ExternalExaminer> update(UUID id, ExternalExaminerRequest request);

    /**
     * Deletes the External Examiner, unless they are an Examiner on a Graduation.
     *
     * @throws ExaminesGraduationException if they are an Examiner on a Graduation
     */
    Uni<Void> delete(UUID id);
}
