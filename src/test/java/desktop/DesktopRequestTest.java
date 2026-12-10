package desktop;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

@Tag("unit")
class DesktopRequestTest {
    @ParameterizedTest
    @ValueSource(strings = {"[]", "null", "false"})
    void requiresAnObjectAtTheRequestBoundary(String jsonValue) {
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                () -> new DesktopRequest(JsonParser.parseString(jsonValue)));
        assertEquals("A JSON request object is required.", failure.getMessage());
    }

    @ParameterizedTest
    @ValueSource(longs = {
        Long.MIN_VALUE, Integer.MIN_VALUE - 1L, Integer.MIN_VALUE, -1, 0,
        Integer.MAX_VALUE, Integer.MAX_VALUE + 1L, 9_007_199_254_740_993L, Long.MAX_VALUE
    })
    void readsSignedIntegralJsonNumbersWithoutNarrowing(long expected) {
        assertEquals(expected, request(Long.toString(expected)).number("value"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "-9223372036854775809", "9223372036854775808", "1.0", "1e3", "\"1\"",
        "true", "null", "[]", "{}"
    })
    void rejectsOverflowAndNonIntegralJsonRepresentations(String jsonValue) {
        assertInvalidField(() -> request(jsonValue).number("value"));
    }

    @ParameterizedTest
    @CsvSource({"0,0", "0001,1", "9007199254740993,9007199254740993",
        "9223372036854775807,9223372036854775807"})
    void readsUnsignedChipStringsExactly(String digits, long expected) {
        JsonObject fields = new JsonObject();
        fields.addProperty("value", digits);
        assertEquals(expected, new DesktopRequest(fields).chips("value"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "\"\"", "\"-1\"", "\"+1\"", "\" 1\"", "\"1.0\"", "\"1e3\"",
        "\"9223372036854775808\"", "1", "[]"
    })
    void rejectsChipOverflowAndValuesOutsideTheDigitStringFormat(String jsonValue) {
        assertInvalidField(() -> request(jsonValue).chips("value"));
    }

    @Test
    void arrayAcceptsEmptyAndPopulatedLists() {
        assertTrue(request("[]").array("value").isEmpty());
        JsonArray values = request("[1,2]").array("value");
        assertEquals(2, values.size());
        assertEquals(1, values.get(0).getAsInt());
        assertEquals(2, values.get(1).getAsInt());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "null", "\"[]\"", "false"})
    void arrayRejectsOtherJsonTypes(String jsonValue) {
        assertInvalidField(() -> request(jsonValue).array("value"));
    }

    @Test
    void flagDefaultsToFalseWhenAbsentAndPreservesBooleanValues() {
        DesktopRequest empty = new DesktopRequest(new JsonObject());
        assertFalse(empty.has("value"));
        assertFalse(empty.flag("value"));
        assertInvalidField(() -> empty.array("value"));
        assertFalse(request("false").flag("value"));
        assertTrue(request("true").flag("value"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "[]", "{}", "0", "\"false\"", "\"true\""})
    void flagRejectsPresentNonBooleanValues(String jsonValue) {
        DesktopRequest present = request(jsonValue);
        assertTrue(present.has("value"));
        assertInvalidField(() -> present.flag("value"));
    }

    private static DesktopRequest request(String jsonValue) {
        JsonObject fields = new JsonObject();
        fields.add("value", JsonParser.parseString(jsonValue));
        return new DesktopRequest(fields);
    }

    private static void assertInvalidField(Executable read) {
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class, read);
        assertEquals("Invalid or missing field: value.", failure.getMessage());
    }
}
