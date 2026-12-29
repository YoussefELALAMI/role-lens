package com.rolelens.api;

import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hosts give a database as one address, with its login inside: {@code postgresql://user:password@host:5432/name}.
 * Java wants the address and the login apart.
 */
final class DatabaseUrl {

    /** In a password, the signs that have a meaning in an address are encoded: {@code %40} for {@code @}. */
    private static final Pattern ADDRESS = Pattern.compile(
            "postgres(?:ql)?://(?<user>[^:@/]+):(?<password>(?:[^@/%]|%[0-9A-Fa-f]{2})+)@(?<host>[^@/]+)/(?<name>[^/]+)");

    private DatabaseUrl() {
    }

    /**
     * @return the settings of Spring for this database
     * @throws IllegalStateException when the address can't be read. The message doesn't repeat it, because it goes to
     *                               the logs and the address has a password
     */
    static Map<String, Object> toSettings(String address) {
        Matcher parts = ADDRESS.matcher(address.strip());
        if (!parts.matches()) {
            throw new IllegalStateException("DATABASE_URL must look like postgresql://user:password@host/name");
        }
        return Map.of(
                "spring.datasource.url", "jdbc:postgresql://" + parts.group("host") + "/" + parts.group("name"),
                "spring.datasource.username", decode(parts.group("user")),
                "spring.datasource.password", decode(parts.group("password")));
    }

    private static String decode(String part) {
        return StringUtils.uriDecode(part, StandardCharsets.UTF_8);
    }
}
