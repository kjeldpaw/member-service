package dk.wandyhwarang.service;

import dk.wandyhwarang.api.ExternalExaminer;
import dk.wandyhwarang.api.ExternalExaminerRequest;
import dk.wandyhwarang.entity.ExternalExaminerEntity;
import dk.wandyhwarang.mapper.ExternalExaminerMapper;
import dk.wandyhwarang.repository.ExternalExaminerRepository;
import dk.wandyhwarang.repository.GraduationRepository;
import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;

import java.util.List;
import java.util.UUID;

@ApplicationScoped
@RequiredArgsConstructor
public class ExternalExaminerServiceImpl implements ExternalExaminerService {
    /**
     * The foreign key from a Graduation's External Examiners to the External Examiner.
     */
    private static final String EXAMINER_ON_GRADUATION = "fk_grad_ext_external_examiner";

    private final ExternalExaminerRepository repository;
    private final GraduationRepository graduationRepository;
    private final ExternalExaminerMapper mapper;

    @Override
    @WithSession
    public Uni<List<ExternalExaminer>> findAll() {
        return repository.findAllByName()
                .map(examiners -> examiners.stream().map(mapper::map).toList());
    }

    @Override
    @WithSession
    public Uni<ExternalExaminer> findById(UUID id) {
        return find(id).map(mapper::map);
    }

    @Override
    @WithTransaction
    public Uni<ExternalExaminer> create(ExternalExaminerRequest request) {
        return repository.persist(mapper.map(request, new ExternalExaminerEntity()))
                .map(mapper::map);
    }

    @Override
    @WithTransaction
    public Uni<ExternalExaminer> update(UUID id, ExternalExaminerRequest request) {
        return find(id).map(entity -> mapper.map(mapper.map(request, entity)));
    }

    @Override
    @WithTransaction
    public Uni<Void> delete(UUID id) {
        return find(id)
                .call(examiner -> graduationRepository.isExaminedBy(examiner)
                        .invoke(examines -> {
                            if (examines) {
                                throw new ExaminesGraduationException();
                            }
                        }))
                .flatMap(repository::delete)
                // Flushed here so a Graduation that gained them since the check is refused like one before it
                .call(repository::flush)
                .onFailure(ExternalExaminerServiceImpl::isExaminerOnGraduation)
                .transform(failure -> new ExaminesGraduationException());
    }

    /**
     * Whether the failure is the database refusing to delete an External Examiner who is an Examiner on a
     * Graduation.
     */
    private static boolean isExaminerOnGraduation(Throwable failure) {
        return failure instanceof ConstraintViolationException violation
                && EXAMINER_ON_GRADUATION.equalsIgnoreCase(violation.getConstraintName());
    }

    private Uni<ExternalExaminerEntity> find(UUID id) {
        return repository.findById(id)
                .onItem().ifNull().failWith(() -> new NotFoundException("External Examiner not found"));
    }
}
