package com.jnapanam.sportszone.security;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

class FlywayMigrationVersionUniquenessTest {
    private static final Pattern VERSIONED_MIGRATION =
            Pattern.compile("V([0-9]+)__.*\\.sql");

    @Test
    void everyApplicationMigrationHasAUniqueVersion() throws Exception {
        var resources = new PathMatchingResourcePatternResolver()
                .getResources("classpath:db/migration/V*.sql");
        Map<String, String> versions = new HashMap<>();
        for (var resource : resources) {
            String filename = resource.getFilename();
            var matcher = VERSIONED_MIGRATION.matcher(filename == null ? "" : filename);
            assertTrue(matcher.matches(), "Unexpected migration filename: " + filename);
            String version = matcher.group(1);
            String previous = versions.putIfAbsent(version, filename);
            assertNull(previous, "Duplicate Flyway version " + version + ": " + previous + " and " + filename);
        }
        assertFalse(versions.isEmpty(), "No application Flyway migrations were discovered");
    }
}
