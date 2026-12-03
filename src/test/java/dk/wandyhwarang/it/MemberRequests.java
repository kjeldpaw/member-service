package dk.wandyhwarang.it;

import io.restassured.response.ValidatableResponse;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static io.restassured.RestAssured.given;

/**
 * Builds and sends the requests the integration tests use to create Members and give them logins over the API.
 */
public final class MemberRequests {

    private MemberRequests() {
    }

    /**
     * A unique email, so each test registers a person that neither the database nor Keycloak knows yet.
     */
    public static String newEmail() {
        return "member-" + UUID.randomUUID() + "@example.com";
    }

    public static Map<String, Object> memberBody(String email, UUID... clubIds) {
        return Map.of(
                "firstName", "Kim",
                "lastName", "Lee",
                "address", Map.of("street", "Main Street 1", "city", "Aarhus", "zipCode", "8000"),
                "email", email,
                "clubIds", Set.of(clubIds));
    }

    /**
     * A Member without a login: no email.
     */
    public static Map<String, Object> memberBodyWithoutEmail(UUID... clubIds) {
        return Map.of(
                "firstName", "Kim",
                "lastName", "Lee",
                "address", Map.of("street", "Main Street 1", "city", "Aarhus", "zipCode", "8000"),
                "clubIds", Set.of(clubIds));
    }

    public static Map<String, Object> updateBody(String firstName, String email) {
        return Map.of(
                "firstName", firstName,
                "lastName", "Lee",
                "address", Map.of("street", "Main Street 1", "city", "Aarhus", "zipCode", "8000"),
                "email", email);
    }

    /**
     * Creates a Member without a login over the API as an Admin.
     *
     * @return the new Member's id
     */
    public static String createWithoutLogin(UUID club) {
        return given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json").body(memberBodyWithoutEmail(club))
                .post("/api/v1/members")
                .then().statusCode(201)
                .extract().path("id");
    }

    /**
     * Gives the Member a login with the email, as whoever the token belongs to.
     */
    public static ValidatableResponse giveLogin(String token, String id, String email) {
        return given()
                .auth().oauth2(token)
                .contentType("application/json").body(Map.of("email", email))
                .post("/api/v1/members/{id}/login", id)
                .then();
    }

    /**
     * Registers a Member over the API as an Admin, so the Member also has a Keycloak user.
     *
     * @return the new Member's id
     */
    public static String register(String email, UUID... clubIds) {
        return given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json").body(memberBody(email, clubIds))
                .post("/api/v1/members")
                .then().statusCode(201)
                .extract().path("id");
    }
}
