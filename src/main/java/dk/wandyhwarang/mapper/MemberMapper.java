package dk.wandyhwarang.mapper;

import dk.wandyhwarang.api.CreateMemberRequest;
import dk.wandyhwarang.api.CreateProfileRequest;
import dk.wandyhwarang.api.Guardian;
import dk.wandyhwarang.api.LookedAfterMember;
import dk.wandyhwarang.api.Member;
import dk.wandyhwarang.api.UpdateMemberRequest;
import dk.wandyhwarang.api.UpdateProfileRequest;
import dk.wandyhwarang.entity.MemberEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

@Mapper(componentModel = "cdi", uses = {AddressMapper.class, ClubMapper.class, ReferenceMapper.class, GraduationMapper.class, OptionalMapper.class})
public interface MemberMapper {

    // Keycloak holds the Role, so the service adds it, and only for Admins.
    // Only the caller's own Profile lists the Members they look after, which the service adds.
    @Mapping(target = "role", ignore = true)
    @Mapping(target = "lookedAfter", ignore = true)
    // Only the response to giving a login says whether the Setup Email was sent, which the service adds.
    @Mapping(target = "setupEmailSent", ignore = true)
    Member map(MemberEntity member);

    // Only their name and how to reach them (ADR 0005)
    Guardian mapGuardian(MemberEntity guardian);

    LookedAfterMember mapLookedAfter(MemberEntity member);

    @FromRequest
    MemberEntity map(CreateMemberRequest request);

    // The email is the Keycloak login, so the service changes it, in Keycloak too.
    // Updating a Member doesn't change their Clubs or their status.
    @FromRequest
    @Mapping(target = "email", ignore = true)
    @Mapping(target = "status", ignore = true)
    MemberEntity map(UpdateMemberRequest request, @MappingTarget MemberEntity entity);

    // The email comes from the logged-in person's token. Someone who logs in is Active.
    @FromRequest
    @Mapping(target = "status", ignore = true)
    MemberEntity map(CreateProfileRequest request, String email);

    // A person cannot change their own email, which is their Keycloak login, their own Clubs or their status.
    @FromRequest
    @Mapping(target = "email", ignore = true)
    @Mapping(target = "status", ignore = true)
    MemberEntity map(UpdateProfileRequest request, @MappingTarget MemberEntity entity);

    /**
     * A request never sets the id or the login, which come from Keycloak, or the relations, which the service
     * resolves.
     */
    @Retention(RetentionPolicy.CLASS)
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "keycloakUserId", ignore = true)
    @Mapping(target = "clubs", ignore = true)
    @Mapping(target = "graduation", ignore = true)
    @Mapping(target = "references", ignore = true)
    @Mapping(target = "guardians", ignore = true)
    @interface FromRequest {
    }
}
