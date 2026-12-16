package lab.aidocuments.app.casetypes;

import lab.aidocuments.core.casetypes.CaseTypes;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The case types, loaded once at start-up. An invalid file stops the API (ADR 0024), and so does a
 * published version that changed or is gone (ADR 0025).
 */
@Configuration(proxyBeanMethods = false)
class CaseTypesConfig {

    @Bean
    CaseTypes caseTypes(CaseTypeProperties properties, CaseTypeVersionLedger ledger) {
        CaseTypeLoader.Loaded loaded = new CaseTypeLoader().load(properties);
        ledger.check(loaded.versions());
        return loaded.caseTypes();
    }
}
