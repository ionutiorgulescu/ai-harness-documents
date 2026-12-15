// Generated from contracts/api.openapi.yaml by `pnpm web:types`. Do not edit.

export interface paths {
    "/actuator/health": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Health, including the database
         * @description UP when the service can serve requests and reach Postgres. Details of each check are
         *     hidden: they would tell a caller more about the system than it needs.
         */
        get: operations["health"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/oauth2/authorization/{realm}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Start signing in to a realm
         * @description Opened by the browser itself (a link or `window.location`), not by `fetch`: it
         *     redirects to the realm's Keycloak sign-in page, where applicants can also register.
         *     Keycloak then sends the browser to `/login/oauth2/code/{realm}`.
         */
        get: operations["signIn"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/login/oauth2/code/{realm}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Where Keycloak returns the browser after signing in
         * @description Exchanges the one-time code for tokens (server to server), starts a new session for
         *     the realm and redirects into the web app: `/applications` for applicants, `/admin` for
         *     admins. Only Keycloak sends browsers here.
         */
        get: operations["signInCallback"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/me": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Who is signed in, and to which realm
         * @description The web app asks this to decide what to show; it never reads a token itself.
         */
        get: operations["me"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/logout": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Sign out
         * @description Ends the session here and returns the address of Keycloak's sign-out page, which ends
         *     the Keycloak session too; the web app opens it (a `fetch` can't follow a redirect to
         *     another site). Keycloak then sends the browser back to the web app. Without a session,
         *     the address is simply the web app's home page.
         */
        post: operations["signOut"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/logout/connect/back-channel/{realm}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Keycloak ended a session (OpenID Connect back-channel logout)
         * @description Called by Keycloak, not by browsers, when one of its sessions ends: signed out there, or
         *     ended by an admin. The body carries a logout token signed by the realm; once its
         *     signature, issuer and audience check out, the API session that came from that Keycloak
         *     session ends too. No CSRF token: the signed logout token is the proof.
         */
        post: operations["backChannelLogout"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/applicant/ping": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Placeholder for the applicant area
         * @description Answers only for a session from the `applicants` realm.
         */
        get: operations["applicantPing"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/admin/ping": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Placeholder for the admin area
         * @description Answers only for a session from the `admins` realm.
         */
        get: operations["adminPing"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
}
export type webhooks = Record<string, never>;
export interface components {
    schemas: {
        /** @enum {string} */
        Realm: "applicants" | "admins";
        /**
         * @example {
         *       "realm": "applicants",
         *       "name": "Ana Test",
         *       "email": "applicant@example.test"
         *     }
         */
        Me: {
            realm: components["schemas"]["Realm"];
            /** @description The full name from the Keycloak account. */
            name: string;
            /** Format: email */
            email: string;
        };
        /**
         * @example {
         *       "signOutUrl": "http://127.0.0.1:5174/"
         *     }
         */
        SignOut: {
            /**
             * Format: uri
             * @description Open this in the browser to finish signing out.
             */
            signOutUrl: string;
        };
        /** @description An OAuth 2.0 error (RFC 6749, section 5.2), as Keycloak expects back. */
        OAuth2Error: {
            /** @example invalid_request */
            error: string;
            error_description?: string;
            error_uri?: string;
        };
        /**
         * @description An RFC 9457 problem.
         * @example {
         *       "title": "Unauthorized",
         *       "status": 401,
         *       "detail": "Sign in first."
         *     }
         */
        Problem: {
            /** Format: uri-reference */
            type?: string;
            title: string;
            status: number;
            detail?: string;
            /** Format: uri-reference */
            instance?: string;
        };
        /**
         * @example {
         *       "status": "UP",
         *       "groups": [
         *         "liveness",
         *         "readiness"
         *       ]
         *     }
         */
        Health: {
            /** @enum {string} */
            status: "UP" | "DOWN" | "OUT_OF_SERVICE" | "UNKNOWN";
            /** @description The health groups that can be asked for separately. */
            groups?: string[];
        };
    };
    responses: {
        /** @description No session, or it expired. */
        NotSignedIn: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"];
            };
        };
        /** @description Signed in, but not allowed (the other realm), or the CSRF token is missing. */
        Forbidden: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"];
            };
        };
    };
    parameters: {
        /** @description The Keycloak realm to sign in to. */
        Realm: components["schemas"]["Realm"];
        /** @description The value of the `XSRF-TOKEN` cookie. */
        Csrf: string;
    };
    requestBodies: never;
    headers: never;
    pathItems: never;
}
export type $defs = Record<string, never>;
export interface operations {
    health: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description The service and its database are up. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/vnd.spring-boot.actuator.v3+json": components["schemas"]["Health"];
                    "application/json": components["schemas"]["Health"];
                };
            };
            /** @description Something the service needs is down, e.g. the database. */
            503: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/vnd.spring-boot.actuator.v3+json": components["schemas"]["Health"];
                    "application/json": components["schemas"]["Health"];
                };
            };
        };
    };
    signIn: {
        parameters: {
            query?: {
                /**
                 * @description Applicants only: open Keycloak's registration form instead of the sign-in form
                 *     (OpenID Connect `prompt=create`). Present or absent; its value is ignored. The admins
                 *     realm has no registration, so there it changes nothing.
                 */
                register?: boolean;
            };
            header?: never;
            path: {
                /** @description The Keycloak realm to sign in to. */
                realm: components["parameters"]["Realm"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Redirect to Keycloak's sign-in page. */
            302: {
                headers: {
                    /** @description The realm's sign-in page, with this request's state and PKCE challenge. */
                    Location?: string;
                    [name: string]: unknown;
                };
                content?: never;
            };
        };
    };
    signInCallback: {
        parameters: {
            query?: {
                /** @description The one-time authorization code. */
                code?: string;
                /** @description The state sent when signing in started; it must match. */
                state?: string;
            };
            header?: never;
            path: {
                /** @description The Keycloak realm to sign in to. */
                realm: components["parameters"]["Realm"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Signed in, or not (a failed sign-in goes back to the web app too). */
            302: {
                headers: {
                    /** @description The web app page to continue on. */
                    Location?: string;
                    [name: string]: unknown;
                };
                content?: never;
            };
        };
    };
    me: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description The signed-in person. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Me"];
                };
            };
            401: components["responses"]["NotSignedIn"];
        };
    };
    signOut: {
        parameters: {
            query?: never;
            header: {
                /** @description The value of the `XSRF-TOKEN` cookie. */
                "X-XSRF-TOKEN": components["parameters"]["Csrf"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Signed out here; open `signOutUrl` to finish. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["SignOut"];
                };
            };
            403: components["responses"]["Forbidden"];
        };
    };
    backChannelLogout: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description The Keycloak realm to sign in to. */
                realm: components["parameters"]["Realm"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/x-www-form-urlencoded": {
                    /** @description A JWT signed by the realm, with the `sid` of the Keycloak session. */
                    logout_token: string;
                };
            };
        };
        responses: {
            /** @description The matching sessions, if any, have ended. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description The logout token is missing or doesn't check out. */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["OAuth2Error"];
                };
            };
        };
    };
    applicantPing: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description The session may use the applicant area. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            401: components["responses"]["NotSignedIn"];
            403: components["responses"]["Forbidden"];
        };
    };
    adminPing: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description The session may use the admin area. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            401: components["responses"]["NotSignedIn"];
            403: components["responses"]["Forbidden"];
        };
    };
}
