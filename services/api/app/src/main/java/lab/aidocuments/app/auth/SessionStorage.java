package lab.aidocuments.app.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.support.GenericConversionService;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.session.config.SessionRepositoryCustomizer;
import org.springframework.session.jdbc.JdbcIndexedSessionRepository;

/**
 * Sessions in Postgres store each attribute encrypted, as JSON ({@link SessionCodec}), instead of
 * Spring Session's default Java serialization (ADR 0021).
 */
@Configuration(proxyBeanMethods = false)
class SessionStorage {

    /**
     * Keycloak's access and refresh tokens are kept in the session, so they end with it. Spring
     * Boot's default keeps them in a map in memory, per person: lost on restart, shared between
     * a person's browsers, and never removed when a session ends.
     */
    @Bean
    OAuth2AuthorizedClientRepository authorizedClients() {
        return new HttpSessionOAuth2AuthorizedClientRepository();
    }

    // A row that can't be read decodes to null, which Spring Session treats as "no such
    // attribute": signed out. Converter's declared non-null result doesn't allow for that.
    @SuppressWarnings("NullAway")
    @Bean
    SessionRepositoryCustomizer<JdbcIndexedSessionRepository> encryptedSessions(AuthProperties auth) {
        SessionCodec codec = new SessionCodec(auth.sessionKey());
        GenericConversionService conversions = new GenericConversionService();
        conversions.addConverter(Object.class, byte[].class, codec::encode);
        conversions.addConverter(byte[].class, Object.class, codec::decode);
        return repository -> repository.setConversionService(conversions);
    }
}
