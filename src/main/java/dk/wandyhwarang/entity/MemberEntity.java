package dk.wandyhwarang.entity;

import dk.wandyhwarang.api.MemberStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Entity
@Table(name = "members")
@Getter
@Setter
public class MemberEntity {
    @Id
    private UUID id;
    /**
     * The id of the Keycloak user this Member logs in as, or null for a Member without a login. Not their id: see
     * ADR 0004.
     */
    @Column(name = "keycloak_user_id")
    private UUID keycloakUserId;
    @Column(name = "first_name", nullable = false)
    private String firstName;
    @Column(name = "last_name", nullable = false)
    private String lastName;
    @Embedded
    private EmbeddedAddress address;
    private String phone;
    /**
     * Whether the Member is Active or Former. The database refuses a Former Member with a login (ADR 0007).
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private MemberStatus status = MemberStatus.ACTIVE;
    /**
     * The email an Active Member logs in with, or null for one without a login. A Former Member's email, if any, is
     * only an address to reach them by.
     */
    private String email;
    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "members_clubs",
            joinColumns = @JoinColumn(name = "member_id"),
            inverseJoinColumns = @JoinColumn(name = "club_id"))
    private Set<ClubEntity> clubs = new HashSet<>();
    @OneToOne
    @JoinColumn(name = "graduation_id")
    private GraduationEntity graduation;
    @OneToMany(mappedBy = "member")
    private Set<ReferenceEntity> references;
    /**
     * The Members who look after this Member. Lazy, as each Guardian is a Member with Guardians of their own.
     */
    @ManyToMany
    @JoinTable(name = "guardians",
            joinColumns = @JoinColumn(name = "member_id"),
            inverseJoinColumns = @JoinColumn(name = "guardian_id"))
    private Set<MemberEntity> guardians = new HashSet<>();

    /**
     * Whether this Member has a login, a Keycloak user to log in as. A Member without one has no Role (ADR 0004).
     */
    public boolean hasLogin() {
        return keycloakUserId != null;
    }

    /**
     * Whether this Member no longer trains (ADR 0007).
     */
    public boolean isFormer() {
        return status == MemberStatus.FORMER;
    }

    /**
     * The ids of the Clubs this Member belongs to.
     */
    public Set<UUID> clubIds() {
        return clubs.stream().map(ClubEntity::getId).collect(Collectors.toSet());
    }

    /**
     * This Member's Graduations, latest first, following each Graduation back to the one before it.
     */
    public List<GraduationEntity> graduationHistory() {
        final var history = new ArrayList<GraduationEntity>();
        for (var current = graduation; current != null; current = current.getPreviousGraduation().orElse(null)) {
            history.add(current);
        }
        return history;
    }
}
