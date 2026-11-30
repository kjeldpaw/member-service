package dk.wandyhwarang.service;

import dk.wandyhwarang.api.Examiner;
import io.smallrye.mutiny.Uni;

import java.util.List;

public interface ExaminerService {

    /**
     * Finds the Members of any Club and the External Examiners whose name matches the query, ordered by last name and
     * then first name across both kinds.
     */
    Uni<List<Examiner>> search(String query);
}
