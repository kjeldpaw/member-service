package dk.wandyhwarang.repository;

import dk.wandyhwarang.api.Examiner;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.UUID;

/**
 * Members and External Examiners together, as the Examiners who can examine a Graduation.
 */
@ApplicationScoped
public class ExaminerRepository {
    /**
     * Both kinds in one query, so a single ordering, the database's, both picks the first results and orders them.
     * Ordering each kind's results apart and merging them by another comparison could drop or misplace a name
     * where the two comparisons disagree, as they do on Æ, Ø, Å and accents.
     */
    private static final String SEARCH = """
            select id, first_name, last_name, external, affiliation, former from (
                select id, first_name, last_name, false as external, cast(null as varchar) as affiliation,
                    status = 'FORMER' as former
                from members where %1$s
                union all
                select id, first_name, last_name, true as external, affiliation, false as former
                from external_examiners where %1$s
            ) examiners
            order by last_name, first_name, id
            limit :limit""".formatted(NameSearch.nameContains("pattern"));

    /**
     * Finds the Members, Active and Former, of any Club and the External Examiners whose first name, last name or full
     * name contains the text, ignoring case, ordered by last name and then first name, and at most the given number of
     * them.
     */
    public Uni<List<Examiner>> searchByName(String text, int limit) {
        return Panache.getSession()
                .chain(session -> session.createNativeQuery(SEARCH, Object[].class)
                        .setParameter("pattern", NameSearch.containing(text))
                        .setParameter("limit", limit)
                        .getResultList())
                .map(rows -> rows.stream().map(ExaminerRepository::examiner).toList());
    }

    private static Examiner examiner(Object[] row) {
        return new Examiner((UUID) row[0], (String) row[1], (String) row[2], (Boolean) row[3], (String) row[4],
                (Boolean) row[5]);
    }
}
