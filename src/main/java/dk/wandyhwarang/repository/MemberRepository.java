package dk.wandyhwarang.repository;

import dk.wandyhwarang.api.MemberStatus;
import dk.wandyhwarang.entity.MemberEntity;
import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.quarkus.panache.common.Sort;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import org.hibernate.reactive.mutiny.Mutiny;

import java.util.List;
import java.util.UUID;

@ApplicationScoped
public class MemberRepository implements PanacheRepositoryBase<MemberEntity, UUID> {
    /**
     * Finds the Members who share at least one Club with the given Member, including that Member.
     */
    public Uni<List<MemberEntity>> findSharingClubWith(MemberEntity member) {
        final var clubIds = member.clubIds();
        if (clubIds.isEmpty()) {
            return Uni.createFrom().item(List.of());
        }
        return find("select distinct m from MemberEntity m join m.clubs c where c.id in ?1", clubIds).list();
    }

    /**
     * Finds the Active Members of every Club who have at least one Graduation, ordered by last name and then first
     * name. A Former Member is never Eligible, so they are left out (ADR 0007).
     */
    public Uni<List<MemberEntity>> findActiveGraduated() {
        return find("graduation is not null and status = ?1", NameSearch.byName(), MemberStatus.ACTIVE).list();
    }

    /**
     * The Member who logs in as the Keycloak user, or null if there is none.
     */
    public Uni<MemberEntity> findByKeycloakUserId(UUID keycloakUserId) {
        return find("keycloakUserId", keycloakUserId).firstResult();
    }

    /**
     * The Members the Guardian looks after, ordered by last name and then first name.
     */
    public Uni<List<MemberEntity>> findLookedAfterBy(MemberEntity guardian) {
        return find("select m from MemberEntity m join m.guardians g where g.id = ?1",
                Sort.by("m.lastName").and("m.firstName").and("m.id"), guardian.getId()).list();
    }

    /**
     * The Member with the id if the Guardian looks after them, or null.
     */
    public Uni<MemberEntity> findLookedAfterBy(MemberEntity guardian, UUID id) {
        return find("select m from MemberEntity m join m.guardians g where m.id = ?1 and g.id = ?2",
                id, guardian.getId()).firstResult();
    }

    /**
     * A Member with the email, ignoring case, as Keycloak does, or null if there is none.
     */
    public Uni<MemberEntity> findByEmail(String email) {
        return find("lower(email) = ?1", email.toLowerCase()).firstResult();
    }

    /**
     * Ends every Guardian link the Member is on, both as Guardian and as the Member looked after.
     */
    public Uni<Void> endGuardianLinks(MemberEntity member) {
        return getSession()
                .chain(session -> session.createNativeQuery("delete from guardians where member_id = :id or guardian_id = :id")
                        .setParameter("id", member.getId())
                        .executeUpdate())
                .replaceWithVoid();
    }

    /**
     * Deletes the Member with the records that depend on them: their References, their Graduation history, their
     * Club links and their place as examiner on other Members' Graduations. Those Graduations themselves are kept.
     */
    public Uni<Void> deleteWithDependents(MemberEntity member) {
        final var history = member.graduationHistory();
        Uni<?> deletes = getSession()
                .chain(session -> session.createMutationQuery("delete from ReferenceEntity r where r.member = :member")
                        .setParameter("member", member)
                        .executeUpdate())
                .chain(() -> getSession())
                .chain(session -> session.createNativeQuery("delete from graduation_members where member_id = :id")
                        .setParameter("id", member.getId())
                        .executeUpdate())
                .chain(() -> delete(member))
                .chain(this::flush);
        // Latest first, as each Graduation is referenced by the one after it
        for (final var graduation : history) {
            deletes = deletes.chain(() -> getSession()).chain(session -> session.remove(graduation))
                    .chain(this::flush);
        }
        return deletes.replaceWithVoid();
    }

    /**
     * Fetches the lazy associations needed to map a member: its references, its Guardians and the Examiners, Members
     * and External Examiners, of every graduation in its graduation history. The fetches run one after another, as a
     * reactive session does not allow concurrent use.
     */
    public Uni<MemberEntity> fetchDetails(MemberEntity member) {
        Uni<?> fetches = member.getReferences() == null
                ? Uni.createFrom().voidItem()
                : Mutiny.fetch(member.getReferences());
        fetches = fetches.chain(() -> Mutiny.fetch(member.getGuardians()));
        for (final var graduation : member.graduationHistory()) {
            final var graduatedBy = graduation.getGraduatedBy();
            if (graduatedBy != null) {
                fetches = fetches.chain(() -> Mutiny.fetch(graduatedBy));
            }
            final var externalExaminers = graduation.getExternalExaminers();
            if (externalExaminers != null) {
                fetches = fetches.chain(() -> Mutiny.fetch(externalExaminers));
            }
        }
        return fetches.replaceWith(member);
    }
}
