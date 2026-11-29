package Model.Animal;

import Exceptions.InvalidAnimalCountException;
import Exceptions.InvalidAnimalTypeException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests the Factory pattern: text input -> correct Animal subclass,
 * and the "invalid animal type" exception.
 */
class AnimalFactoryTest {

    @ParameterizedTest(name = "\"{0}\" creates a {1}")
    @CsvSource({
            "BIRD,        Bird",
            "bird,        Bird",
            "' Mammal ',  Mammal",
            "reptile,     Reptile",
            "AmPhIbIaN,   Amphibian"
    })
    @DisplayName("Creates the right subclass, ignoring case and spaces")
    void createsCorrectSubclass(String type, String expectedClass) throws Exception {
        Animal animal = AnimalFactory.create(type, 2);
        assertEquals(expectedClass, animal.getClass().getSimpleName());
        assertEquals(2, animal.getCount());
    }

    @ParameterizedTest(name = "\"{0}\" is rejected")
    @ValueSource(strings = {"DRAGON", "FISH", "birds", "INSECT"})
    @DisplayName("Unknown animal types throw InvalidAnimalTypeException")
    void unknownTypeThrows(String type) {
        InvalidAnimalTypeException e = assertThrows(InvalidAnimalTypeException.class,
                () -> AnimalFactory.create(type, 1));
        assertEquals(type, e.getInvalidType());
        assertTrue(e.getMessage().contains(type));
    }

    @Test
    @DisplayName("Blank or null animal type is rejected")
    void blankOrNullTypeThrows() {
        assertAll(
                () -> assertThrows(InvalidAnimalTypeException.class, () -> AnimalFactory.create("", 1)),
                () -> assertThrows(InvalidAnimalTypeException.class, () -> AnimalFactory.create("   ", 1)),
                () -> assertThrows(InvalidAnimalTypeException.class, () -> AnimalFactory.create(null, 1)),
                () -> assertThrows(InvalidAnimalTypeException.class, () -> AnimalFactory.create(null, 1, true))
        );
    }

    @Test
    @DisplayName("Valid type with count 0 throws InvalidAnimalCountException")
    void zeroCountThrows() {
        assertThrows(InvalidAnimalCountException.class, () -> AnimalFactory.create("BIRD", 0));
        assertThrows(InvalidAnimalCountException.class, () -> AnimalFactory.create("MAMMAL", -3, false));
    }

    @Test
    @DisplayName("Type is checked before count: bad type wins over bad count")
    void typeCheckedBeforeCount() {
        assertThrows(InvalidAnimalTypeException.class, () -> AnimalFactory.create("DRAGON", 0));
    }

    @Test
    @DisplayName("Special-condition flag maps to each subclass's own state")
    void specialConditionMapsToSubclassState() throws Exception {
        // For birds the flag means "grounded", so it is inverted into flightCapable.
        assertFalse(((Bird) AnimalFactory.create("BIRD", 1, true)).isFlightCapable());
        assertTrue(((Bird) AnimalFactory.create("BIRD", 1, false)).isFlightCapable());

        assertTrue(((Mammal) AnimalFactory.create("MAMMAL", 1, true)).hasDependentYoung());
        assertFalse(((Reptile) AnimalFactory.create("REPTILE", 1, false)).isVenomous());
        assertTrue(((Amphibian) AnimalFactory.create("AMPHIBIAN", 1, true)).isAtDehydrationRisk());
    }

    @Test
    @DisplayName("Two-argument create uses each subclass's default state")
    void twoArgCreateUsesDefaults() throws Exception {
        assertTrue(((Bird) AnimalFactory.create("BIRD", 1)).isFlightCapable());
        assertTrue(((Reptile) AnimalFactory.create("REPTILE", 1)).isVenomous());
        assertFalse(((Mammal) AnimalFactory.create("MAMMAL", 1)).hasDependentYoung());
    }

    @Test
    @DisplayName("isValidType never throws and answers correctly")
    void isValidType() {
        assertTrue(AnimalFactory.isValidType("reptile"));
        assertTrue(AnimalFactory.isValidType(" AMPHIBIAN "));
        assertFalse(AnimalFactory.isValidType("DRAGON"));
        assertFalse(AnimalFactory.isValidType(""));
        assertFalse(AnimalFactory.isValidType(null));
    }

    @Test
    @DisplayName("VALID_TYPES lists the four supported categories")
    void validTypesList() {
        assertEquals(List.of("BIRD", "MAMMAL", "REPTILE", "AMPHIBIAN"), AnimalFactory.VALID_TYPES);
    }
}
