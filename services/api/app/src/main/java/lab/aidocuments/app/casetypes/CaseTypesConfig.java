package lab.aidocuments.app.casetypes;

import lab.aidocuments.core.casetypes.CaseTypes;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The case types, loaded once at start-up; an invalid one stops the API (ADR 0024). */
@Configuration(proxyBeanMethods = false)
class CaseTypesConfig {

    @Bean
    CaseTypes caseTypes(CaseTypeProperties properties) {
        return new CaseTypeLoader().load(properties);
    }
}
