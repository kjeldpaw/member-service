package dk.wandyhwarang.service;

/**
 * An External Examiner who is an Examiner on a Graduation cannot be deleted (ADR 0006), so their Graduations keep
 * showing who examined them. Removing them from those Graduations first allows it.
 */
public class ExaminesGraduationException extends RuntimeException {

    public ExaminesGraduationException() {
        super("External Examiner is an Examiner on a Graduation");
    }
}
