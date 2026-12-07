package com.example.financetracker.ledger.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

/**
 * D-1520: the dev stack's relaxed hourly invite limit can't be active in production. The api's defaults are D-29's
 * (10 a minute, 50 an hour, with no placeholder), production's compose file sets neither limit and gives the api no
 * env_file, the base and local compose files set none, and only the dev overlay (docker-compose.dev.yml, which
 * ./dev.sh alone uses) raises the hourly one. It reads the repository next to backend/ (D-1524).
 */
class InviteLimitConfigurationTests {

    private static final String PRODUCTION = "deploy/app/docker-compose.yml";

    /** The repository's root: the first folder up from here that holds production's compose file. */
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

    private static String read(String file) throws IOException {
        return Files.readString(repository().resolve(file));
    }

    @Test
    void theApisDefaultsAreTenAMinuteAndFiftyAnHour() {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        Properties properties = yaml.getObject();
        assertThat(properties).isNotNull();
        assertThat(properties.getProperty("app.family.invites.per-minute")).isEqualTo("10");
        assertThat(properties.getProperty("app.family.invites.per-hour")).isEqualTo("50");
    }

    @Test
    void productionsComposeFileSetsNoInviteLimitAndTheApiHasNoEnvFile() throws IOException {
        String production = read(PRODUCTION);
        assertThat(production).doesNotContain("APP_FAMILY_INVITES");
        // The api service's block: from "  api:" to the next service at the same indentation.
        Matcher api = Pattern.compile("(?ms)^  api:\\n(.*?)(?=^  \\S|^\\S|\\z)").matcher(production);
        assertThat(api.find()).as("the api service in " + PRODUCTION).isTrue();
        assertThat(api.group(1)).as("the api service's settings").doesNotContain("env_file");
    }

    @Test
    void onlyTheDevOverlayRaisesTheHourlyLimit() throws IOException {
        assertThat(read("docker-compose.yml")).doesNotContain("APP_FAMILY_INVITES");
        assertThat(read("docker-compose.local.yml")).doesNotContain("APP_FAMILY_INVITES");
        assertThat(read("docker-compose.dev.yml"))
                .contains("APP_FAMILY_INVITES_PER_HOUR: \"1000\"")
                .doesNotContain("APP_FAMILY_INVITES_PER_MINUTE");
    }
}
