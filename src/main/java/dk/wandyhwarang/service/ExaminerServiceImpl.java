package dk.wandyhwarang.service;

import dk.wandyhwarang.api.Examiner;
import dk.wandyhwarang.mapper.GraduationMapper;
import dk.wandyhwarang.repository.ExternalExaminerRepository;
import dk.wandyhwarang.repository.MemberRepository;
import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import lombok.RequiredArgsConstructor;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

@ApplicationScoped
@RequiredArgsConstructor
public class ExaminerServiceImpl implements ExaminerService {
    static final int MINIMUM_QUERY_LENGTH = 2;
    static final int MAXIMUM_RESULTS = 20;

    /**
     * By last name, then first name, ignoring case like the database's ordering mostly does, then by id so the order
     * is stable.
     */
    private static final Comparator<Examiner> BY_NAME = Comparator
            .comparing(Examiner::lastName, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(Examiner::firstName, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(examiner -> examiner.id().toString());

    private final MemberRepository repository;
    private final ExternalExaminerRepository externalExaminerRepository;
    private final GraduationMapper mapper;

    @Override
    @WithSession
    public Uni<List<Examiner>> search(String query) {
        final var text = query == null ? "" : query.strip();
        if (text.length() < MINIMUM_QUERY_LENGTH) {
            return Uni.createFrom().failure(new QueryTooShortException(MINIMUM_QUERY_LENGTH));
        }
        // Each kind's first results by name are enough to find the first of both together. The reactive session
        // does not allow concurrent use, so one search runs after the other.
        return repository.searchByName(text, MAXIMUM_RESULTS)
                .chain(members -> externalExaminerRepository.searchByName(text, MAXIMUM_RESULTS)
                        .map(externals -> Stream.concat(
                                        members.stream().map(mapper::map),
                                        externals.stream().map(mapper::map))
                                .sorted(BY_NAME)
                                .limit(MAXIMUM_RESULTS)
                                .toList()));
    }
}
