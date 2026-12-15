package lab.aidocuments.app.auth;

import java.util.Arrays;
import java.util.Optional;

/**
 * The two Keycloak realms (ADR 0008). The id is the realm's name in Keycloak, and also the
 * Spring Security client registration id, so a session's realm is the registration it signed in
 * through.
 */
public enum Realm {
    APPLICANTS("applicants"),
    ADMINS("admins");

    private final String id;

    Realm(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static Optional<Realm> fromId(String id) {
        return Arrays.stream(values()).filter(realm -> realm.id.equals(id)).findFirst();
    }
}
