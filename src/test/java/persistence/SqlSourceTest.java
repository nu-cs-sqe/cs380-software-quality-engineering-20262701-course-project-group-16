package persistence;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("integration")
class SqlSourceTest {
    @Test
    void reportsThePathWhenTheResourceIsMissing() {
        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> SqlSource.read("fixture/absent-statement"));
        assertEquals("Missing SQL resource: /sql/fixture/absent-statement.sql",
                failure.getMessage());
    }

    @Test
    void distinguishesAnEmptyResourceFromAMissingOne() {
        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> SqlSource.read("fixture/empty-statement"));
        assertEquals("Empty SQL resource: /sql/fixture/empty-statement.sql",
                failure.getMessage());
    }

    @Test
    void preservesTheLogicalPathAndCauseWhenTheResourceCannotBeOpened(@TempDir Path directory)
            throws IOException {
        URL unavailable = directory.resolve("unavailable.sql").toUri().toURL();
        String resourcePath = "/sql/profiles/read-version.sql";

        UncheckedIOException failure = assertThrows(UncheckedIOException.class,
                () -> SqlSource.readStatement(resourcePath, unavailable));

        assertEquals("Could not read SQL resource: " + resourcePath, failure.getMessage());
        FileNotFoundException cause = assertInstanceOf(FileNotFoundException.class,
                failure.getCause());
        assertTrue(cause.getMessage().contains("unavailable.sql"));
    }

    @Test
    void loadsTheVersionQueryFromTheProductionResources() {
        assertEquals("PRAGMA user_version", SqlSource.read("profiles/read-version").strip());
    }
}
