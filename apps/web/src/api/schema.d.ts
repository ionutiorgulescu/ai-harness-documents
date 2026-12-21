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
    "/case-types": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The forms one can apply with
         * @description Each case type at its latest version, in short, by id. A new case type is a new file in
         *     `case-types/`, so this list grows without code changes (ADR 0024).
         */
        get: operations["listCaseTypes"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/case-types/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One form in full, at its latest version
         * @description What the web app draws the form from: the documents to upload, the fields read from each,
         *     and the fields the applicant fills in. Every default from the case-type schema is filled
         *     in, so the page never needs to know them.
         */
        get: operations["getCaseType"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/applications": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The applicant's own applications
         * @description Applicants only; each sees only their own.
         */
        get: operations["listApplications"];
        put?: never;
        /**
         * Send an application
         * @description The form and its documents in one request, sent in one go (ADR 0027). Applicants only.
         *
         *     - The `application` part is JSON: the case type, the version the form was drawn from,
         *       and the values, by field id.
         *     - Each document is a part named `document:<document id>`, one file each.
         *
         *     The API checks everything against that case-type version, whatever the browser checked:
         *     each value against its field's type and limits, each required document present, each
         *     file's type by its first bytes (not its name), its size against the document's
         *     `maxSizeMb`. If anything is wrong, nothing is stored and every problem is listed.
         *
         *     Once stored, the application's message to the agent and the "we're processing it" email
         *     to the account's address are sent in the background (ADR 0028).
         *
         *     Sending again with the same `Idempotency-Key` changes nothing: the answer is the
         *     application saved the first time, as a `201` again (ADR 0031).
         */
        post: operations["sendApplication"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/applications/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One of the applicant's applications
         * @description Applicants only. Someone else's application answers `404`, as a missing one does, so ids
         *     can't be probed.
         */
        get: operations["getApplication"];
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
         * @description A case type's id, as in `case-types/<id>/`.
         * @example car-sale
         */
        CaseTypeId: string;
        CaseTypeSummaries: components["schemas"]["CaseTypeSummary"][];
        /**
         * @example {
         *       "id": "car-sale",
         *       "version": 1,
         *       "title": "Sell a car",
         *       "description": "For someone selling a car registered in Romania."
         *     }
         */
        CaseTypeSummary: {
            id: components["schemas"]["CaseTypeId"];
            /** @description The latest version, the one new applications use. */
            version: number;
            title: string;
            description?: string;
        };
        /**
         * @description One version of a case type, in the shape of its file (`contracts/case-type.schema.json`)
         *     with every default filled in.
         */
        CaseType: {
            id: components["schemas"]["CaseTypeId"];
            version: number;
            title: string;
            description?: string;
            documents: components["schemas"]["DocumentType"][];
            /** @description The fields the applicant fills in. */
            form: components["schemas"]["Field"][];
        };
        DocumentType: {
            id: string;
            title: string;
            help?: string;
            accept: ("application/pdf" | "image/jpeg" | "image/png")[];
            maxSizeMb: number;
            /** @description The fields read from this document. */
            read: components["schemas"]["Field"][];
        };
        /** @description A field; its `type` says which limits it has. */
        Field: components["schemas"]["TextField"] | components["schemas"]["DateField"] | components["schemas"]["NumberField"] | components["schemas"]["ChoiceField"] | components["schemas"]["YesNoField"] | components["schemas"]["EmailField"];
        TextField: {
            id: string;
            label: string;
            help?: string;
            /**
             * @description discriminator enum property added by openapi-typescript
             * @enum {string}
             */
            type: "text";
            required: boolean;
            minLength?: number;
            maxLength: number;
            /** @description A regular expression the whole value must match. */
            pattern?: string;
            multiline: boolean;
        };
        DateField: {
            id: string;
            label: string;
            help?: string;
            /**
             * @description discriminator enum property added by openapi-typescript
             * @enum {string}
             */
            type: "date";
            required: boolean;
            min?: components["schemas"]["DateLimit"];
            max?: components["schemas"]["DateLimit"];
        };
        /** @description A date (`YYYY-MM-DD`), or `today`, the day the value is checked. */
        DateLimit: string;
        NumberField: {
            id: string;
            label: string;
            help?: string;
            /**
             * @description discriminator enum property added by openapi-typescript
             * @enum {string}
             */
            type: "number";
            required: boolean;
            min?: number;
            max?: number;
            /** @description Whole numbers only. */
            integer: boolean;
            /** @description Shown next to the value, e.g. `RON`. */
            unit?: string;
        };
        ChoiceField: {
            id: string;
            label: string;
            help?: string;
            /**
             * @description discriminator enum property added by openapi-typescript
             * @enum {string}
             */
            type: "choice";
            required: boolean;
            options: {
                value: string;
                label: string;
            }[];
        };
        YesNoField: {
            id: string;
            label: string;
            help?: string;
            /**
             * @description discriminator enum property added by openapi-typescript
             * @enum {string}
             */
            type: "yes-no";
            required: boolean;
        };
        EmailField: {
            id: string;
            label: string;
            help?: string;
            /**
             * @description discriminator enum property added by openapi-typescript
             * @enum {string}
             */
            type: "email";
            required: boolean;
        };
        /** Format: uuid */
        ApplicationId: string;
        /**
         * @description The multipart body of `POST /applications`: the `application` part, and one
         *     `document:<document id>` part per document.
         */
        ApplicationUpload: {
            application: components["schemas"]["ApplicationForm"];
        } & {
            [key: string]: string;
        };
        /**
         * @example {
         *       "caseTypeId": "car-sale",
         *       "version": 1,
         *       "values": {
         *         "vin": "WVWZZZ1KZAW000001",
         *         "sold-on": "2026-12-01",
         *         "price": 25000
         *       }
         *     }
         */
        ApplicationForm: {
            caseTypeId: components["schemas"]["CaseTypeId"];
            /** @description The case-type version the form was drawn from. */
            version: number;
            values: components["schemas"]["FieldValues"];
        };
        /**
         * @description Values by field id. A text, date, choice or email field takes a string (a date as
         *     `YYYY-MM-DD`); a number field a number; a yes-no field a boolean. An optional field
         *     left empty is left out.
         */
        FieldValues: {
            [key: string]: string | number | boolean;
        };
        /**
         * @description Where the application is (ADR 0037, 0041). It only moves forward:
         *
         *     - `received`: stored, waiting to be read.
         *     - `reading`: its documents are being read.
         *     - `read`: every document is read; checking it comes next. A case type without rules
         *       stops here.
         *     - `checking`: the agent is applying the case type's rules.
         *     - `accepted`: every rule passed.
         *     - `rejected`: a rule that rejects failed; the application's `reasons` say which.
         *     - `with-admin`: the agent couldn't decide alone, and an admin will (phase 8).
         * @enum {string}
         */
        ApplicationStatus: "received" | "reading" | "read" | "checking" | "accepted" | "rejected" | "with-admin";
        /** @description The case type and version an application was sent with. */
        ApplicationCaseType: {
            id: components["schemas"]["CaseTypeId"];
            version: number;
            title: string;
        };
        ApplicationSummaries: components["schemas"]["ApplicationSummary"][];
        ApplicationSummary: {
            id: components["schemas"]["ApplicationId"];
            caseType: components["schemas"]["ApplicationCaseType"];
            status: components["schemas"]["ApplicationStatus"];
            /** Format: date-time */
            sentAt: string;
        };
        Application: {
            id: components["schemas"]["ApplicationId"];
            caseType: components["schemas"]["ApplicationCaseType"];
            status: components["schemas"]["ApplicationStatus"];
            /** Format: date-time */
            sentAt: string;
            values: components["schemas"]["FieldValues"];
            documents: components["schemas"]["SentDocument"][];
            /**
             * @description Only when `rejected`: why, one reason per failed rule, in the case type's own words
             *     (ADR 0033). They hold no personal data.
             */
            reasons?: string[];
        };
        /** @description A document as stored. Its file's name isn't kept (ADR 0027). */
        SentDocument: {
            /** @description The document's id in the case type. */
            id: string;
            title: string;
            /**
             * @description As judged from the file's first bytes.
             * @enum {string}
             */
            contentType: "application/pdf" | "image/jpeg" | "image/png";
            sizeBytes: number;
        };
        /**
         * @description A `400` for an application that doesn't meet its case type.
         * @example {
         *       "title": "Bad Request",
         *       "status": 400,
         *       "detail": "The application has 2 problems.",
         *       "problems": [
         *         {
         *           "at": "values.vin",
         *           "message": "17 letters and digits, without I, O or Q."
         *         },
         *         {
         *           "at": "documents.sale-contract",
         *           "message": "Attach this document."
         *         }
         *       ]
         *     }
         */
        InvalidApplication: components["schemas"]["Problem"] & {
            problems: components["schemas"]["ApplicationProblem"][];
        };
        ApplicationProblem: {
            /**
             * @description Where: `values.<field id>`, `documents.<document id>`, or `application` for the
             *     request as a whole (its parts and its `Idempotency-Key`).
             * @example values.vin
             * @example documents.id-card
             * @example application
             */
            at: string;
            /** @description Plain words for the applicant. */
            message: string;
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
        /** @description A random UUID the form makes when it opens, the same on every try of one send (ADR 0031). */
        IdempotencyKey: string;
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
    listCaseTypes: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Every case type, sorted by id. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["CaseTypeSummaries"];
                };
            };
            401: components["responses"]["NotSignedIn"];
        };
    };
    getCaseType: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: components["schemas"]["CaseTypeId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description The case type's latest version. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["CaseType"];
                };
            };
            401: components["responses"]["NotSignedIn"];
            /** @description No case type has that id. */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/problem+json": components["schemas"]["Problem"];
                };
            };
        };
    };
    listApplications: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description The applicant's applications, newest first. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApplicationSummaries"];
                };
            };
            401: components["responses"]["NotSignedIn"];
            403: components["responses"]["Forbidden"];
        };
    };
    sendApplication: {
        parameters: {
            query?: never;
            header: {
                /** @description The value of the `XSRF-TOKEN` cookie. */
                "X-XSRF-TOKEN": components["parameters"]["Csrf"];
                /** @description A random UUID the form makes when it opens, the same on every try of one send (ADR 0031). */
                "Idempotency-Key": components["parameters"]["IdempotencyKey"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "multipart/form-data": components["schemas"]["ApplicationUpload"];
            };
        };
        responses: {
            /**
             * @description Stored, now or by an earlier send with the same key. `Location` is the application's
             *     address.
             */
            201: {
                headers: {
                    Location: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Application"];
                };
            };
            /** @description The application doesn't meet its case type; nothing was stored. */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/problem+json": components["schemas"]["InvalidApplication"];
                };
            };
            401: components["responses"]["NotSignedIn"];
            403: components["responses"]["Forbidden"];
            /**
             * @description The form was drawn from a version that is no longer the latest; reload it and send
             *     again. New applications always use a case type's latest version (ADR 0025).
             */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/problem+json": components["schemas"]["Problem"];
                };
            };
            /** @description A file, or the whole request, is larger than the API accepts at all. */
            413: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/problem+json": components["schemas"]["Problem"];
                };
            };
        };
    };
    getApplication: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: components["schemas"]["ApplicationId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description The application, with its values and the documents sent. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Application"];
                };
            };
            401: components["responses"]["NotSignedIn"];
            403: components["responses"]["Forbidden"];
            /** @description No application of this applicant has that id. */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/problem+json": components["schemas"]["Problem"];
                };
            };
        };
    };
}
