package persistence;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/** Loads immutable SQL shipped with the application. A missing file is a packaging error. */
final class SqlSource {
    private SqlSource() { }

    static String read(String name) {
        String path = "/sql/" + name + ".sql";
        URL url = Optional.ofNullable(SqlSource.class.getResource(path))
                .orElseThrow(() -> new IllegalStateException("Missing SQL resource: " + path));

        return readStatement(path, url);
    }

    static String readStatement(String path, URL resource) {
        try (InputStream stream = resource.openStream()) {
            String statement = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            if (statement.isBlank()) {
                throw new IllegalStateException("Empty SQL resource: " + path);
            }
            return statement;
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not read SQL resource: " + path, failure);
        }
    }
}
