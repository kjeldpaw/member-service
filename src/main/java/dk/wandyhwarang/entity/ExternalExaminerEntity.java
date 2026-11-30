package dk.wandyhwarang.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

/**
 * A person outside Wandy Hwa Rang who can examine Graduations. Not a Member (ADR 0006): no Club, login or Role.
 */
@Entity
@Table(name = "external_examiners")
@Getter
@Setter
public class ExternalExaminerEntity {
    @Id
    @GeneratedValue
    private UUID id;
    @Column(name = "first_name", nullable = false)
    private String firstName;
    @Column(name = "last_name", nullable = false)
    private String lastName;
    /**
     * Where they come from, such as Kukkiwon or another club, or null if unknown.
     */
    private String affiliation;
}
