package com.example.financetracker.ledger.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/**
 * DOM-1b, DOM-2: production's compose file passes the api the issuer and its public address from deploy/app/.env;
 * without those lines the defaults are zettelkast.com's (since DOM-2), and a domain rollback sets both lines to the old
 * finance-nl.com addresses (deploy/RUNBOOK.md, "Move to zettelkast.com"). It reads
 * the repository next to backend/ (D-1524), as {@link InviteLimitConfigurationTests} does.
 */
class PublicAddressConfigurationTests {

    private static final String PRODUCTION = "deploy/app/docker-compose.yml";

    private static Path repository() {
        for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
            if (Files.isRegularFile(dir.resolve(PRODUCTION))) {
                return dir;
            }
        }
        return fail("No folder above " + Path.of("").toAbsolutePath() + " holds " + PRODUCTION
                + ": run the backend tests from a checkout of the whole repository (in Docker, mount the repository "
                + "root, not backend/ alone; docs/claude/importer-and-testing.md)");
    }

    private static String apiService() throws IOException {
        String production = Files.readString(repository().resolve(PRODUCTION));
        Matcher api = Pattern.compile("(?ms)^  api:\\n(.*?)(?=^  \\S|^\\S|\\z)").matcher(production);
        assertThat(api.find()).as("the api service in " + PRODUCTION).isTrue();
        return api.group(1);
    }

    @Test
    void productionGivesTheApiTheIssuerAndPublicAddressWithZettelkastDefaults() throws IOException {
        String api = apiService();
        assertThat(api).containsOnlyOnce(
                "\n      KEYCLOAK_ISSUER_URL: ${KEYCLOAK_ISSUER_URL:-https://auth.zettelkast.com/realms/myapps}\n");
        assertThat(api).containsOnlyOnce("\n      APP_PUBLIC_URL: ${APP_PUBLIC_URL:-https://finance.zettelkast.com}\n");
        // Each set once: no second line of either key further down overrides the defaults.
        assertThat(Pattern.compile("(?m)^\\s+KEYCLOAK_ISSUER_URL:").matcher(api).results().count()).isEqualTo(1);
        assertThat(Pattern.compile("(?m)^\\s+APP_PUBLIC_URL:").matcher(api).results().count()).isEqualTo(1);
    }
}
