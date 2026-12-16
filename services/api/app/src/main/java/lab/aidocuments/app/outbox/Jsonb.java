package lab.aidocuments.app.outbox;

import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import org.postgresql.util.PGobject;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.data.convert.ReadingConverter;
import org.springframework.data.convert.WritingConverter;
import org.springframework.data.jdbc.core.convert.JdbcCustomConversions;

/**
 * A {@code JSONB} column's value, as JSON text. Spring Data JDBC knows no JSON type, so two
 * converters turn it into Postgres's own {@link PGobject} and back (like a TypeORM column
 * transformer).
 */
public record Jsonb(String json) {

    @Configuration(proxyBeanMethods = false)
    static class Conversions {

        @Bean
        JdbcCustomConversions jdbcCustomConversions() {
            return new JdbcCustomConversions(List.of(new ToPostgres(), new FromPostgres()));
        }
    }

    @WritingConverter
    static final class ToPostgres implements Converter<Jsonb, PGobject> {
        @Override
        public PGobject convert(Jsonb value) {
            PGobject object = new PGobject();
            object.setType("jsonb");
            try {
                object.setValue(value.json());
            } catch (SQLException e) {
                throw new IllegalStateException(e); // setValue only stores the text
            }
            return object;
        }
    }

    @ReadingConverter
    static final class FromPostgres implements Converter<PGobject, Jsonb> {
        @Override
        public Jsonb convert(PGobject object) {
            // Never null in practice: the JSONB columns are NOT NULL.
            return new Jsonb(Objects.requireNonNullElse(object.getValue(), "null"));
        }
    }
}
