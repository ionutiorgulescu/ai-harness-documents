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
}
export type webhooks = Record<string, never>;
export interface components {
    schemas: {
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
    responses: never;
    parameters: never;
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
}
