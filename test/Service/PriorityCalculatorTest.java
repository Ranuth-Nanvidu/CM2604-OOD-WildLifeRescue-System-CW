package Service;

import Exceptions.InvalidPriorityException;
import Model.RescueIncident;
import TestSupport.TestData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static TestSupport.TestData.BASE_TIME;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Score = condition + danger + count (capped) + location risk + animal vulnerability.
 * Level: >= 70 CRITICAL, >= 50 HIGH, >= 30 MEDIUM, else LOW.
 */
class PriorityCalculatorTest {

    private PriorityCalculator calculator;

    @BeforeEach
    void setUp() {
        calculator = new PriorityCalculator();
    }

    @ParameterizedTest(name = "{0} x{1}, {3}, danger={5} at \"{4}\" -> {6} {7}")
    @CsvSource({
            // type,     count, special, condition, location,                              danger, score, level
            "BIRD,       1,     true,    INJURED,   'Galle Road, Kollupitiya',            true,   99,    CRITICAL",
            "REPTILE,    1,     true,    TRAPPED,   'Dehiwala Junction, near the canal',  true,   65,    HIGH",
            "AMPHIBIAN,  1,     false,   ABANDONED, Viharamahadevi Park,                   false,  31,    MEDIUM",
            "MAMMAL,     1,     false,   DISPLACED, Independence Square,                   false,  22,    LOW",
            "MAMMAL,     10,    true,    TRAPPED,   Construction site in Malabe,           false,  77,    CRITICAL",
            "BIRD,       3,     false,   INJURED,   Rooftop of Liberty Plaza,              false,  72,    CRITICAL",
            "REPTILE,    2,     false,   DISPLACED, Garden in Nugegoda,                    true,   54,    HIGH"
    })
    @DisplayName("Known inputs give the expected score and level")
    void knownScores(String type, int count, boolean special, String condition, String location,
                     boolean danger, int expectedScore, String expectedLevel) throws Exception {
        RescueIncident incident = TestData.incident("INC-0001", type, count, special, condition,
                location, danger, BASE_TIME);

        assertEquals(expectedScore, calculator.calculateScore(incident));
        calculator.assess(incident);
        assertEquals(expectedScore, incident.getPriorityScore());
        assertEquals(expectedLevel, incident.getPriorityLevel());
    }

    @ParameterizedTest(name = "score {0} -> {1}")
    @CsvSource({
            "0,   LOW",
            "29,  LOW",
            "30,  MEDIUM",
            "49,  MEDIUM",
            "50,  HIGH",
            "69,  HIGH",
            "70,  CRITICAL",
            "150, CRITICAL"
    })
    @DisplayName("classify uses the right thresholds (boundary values)")
    void classifyBoundaries(int score, String expected) throws Exception {
        assertEquals(expected, calculator.classify(score));
    }

    @Test
    @DisplayName("classify rejects a negative score")
    void classifyNegative() {
        assertThrows(InvalidPriorityException.class, () -> calculator.classify(-1));
    }

    @ParameterizedTest(name = "\"{0}\" -> {1} points")
    @CsvSource({
            "INJURED,     30",
            "TRAPPED,     25",
            "ABANDONED,   20",
            "DISPLACED,   10",
            "' injured ', 30"
    })
    @DisplayName("Condition points, case-insensitive")
    void conditionPoints(String condition, int expected) throws Exception {
        assertEquals(expected, calculator.getConditionPoints(condition));
    }

    @Test
    @DisplayName("Unknown, blank or null condition throws InvalidPriorityException")
    void invalidCondition() {
        assertThrows(InvalidPriorityException.class, () -> calculator.getConditionPoints("SICK"));
        assertThrows(InvalidPriorityException.class, () -> calculator.getConditionPoints(" "));
        assertThrows(InvalidPriorityException.class, () -> calculator.getConditionPoints(null));
    }

    @Test
    @DisplayName("Immediate danger adds 30 points")
    void dangerPoints() {
        assertEquals(30, calculator.getDangerPoints(true));
        assertEquals(0, calculator.getDangerPoints(false));
    }

    @ParameterizedTest(name = "{0} animal(s) -> {1} points")
    @CsvSource({"1, 4", "2, 8", "5, 20", "6, 20", "100, 20", "0, 0", "-3, 0"})
    @DisplayName("Count points are 4 per animal, capped at 5 animals")
    void countPoints(int count, int expected) {
        assertEquals(expected, calculator.getCountPoints(count));
    }

    @ParameterizedTest(name = "\"{0}\" is high risk")
    @ValueSource(strings = {"Galle Road", "Southern Expressway HIGHWAY exit", "near the river",
            "Construction site", "On a rooftop", "roadside drain"})
    @DisplayName("High-risk keywords are found anywhere, in any case")
    void highRiskLocations(String location) {
        assertTrue(calculator.isHighRiskLocation(location));
        assertEquals(20, calculator.getLocationPoints(location));
    }

    @ParameterizedTest(name = "\"{0}\" is not high risk")
    @ValueSource(strings = {"Broadway Mall", "Viharamahadevi Park", "Crossroads", ""})
    @DisplayName("Keywords must start a word (no false match inside 'Broadway')")
    void safeLocations(String location) {
        assertFalse(calculator.isHighRiskLocation(location));
        assertEquals(0, calculator.getLocationPoints(location));
    }

    @Test
    @DisplayName("Null location is treated as not high risk")
    void nullLocation() {
        assertFalse(calculator.isHighRiskLocation(null));
    }

    @Test
    @DisplayName("Changing only immediate danger changes the score by exactly 30")
    void dangerIsIsolatedFactor() throws Exception {
        RescueIncident safe = TestData.incident("INC-0001", "MAMMAL", 2, false, "TRAPPED", "Park", false, BASE_TIME);
        RescueIncident danger = TestData.incident("INC-0002", "MAMMAL", 2, false, "TRAPPED", "Park", true, BASE_TIME);
        assertEquals(30, calculator.calculateScore(danger) - calculator.calculateScore(safe));
    }

    @Test
    @DisplayName("Animal vulnerability is added polymorphically (grounded bird +5)")
    void vulnerabilityFromSubclass() throws Exception {
        RescueIncident flying = TestData.incident("INC-0001", "BIRD", 1, false, "DISPLACED", "Park", false, BASE_TIME);
        RescueIncident grounded = TestData.incident("INC-0002", "BIRD", 1, true, "DISPLACED", "Park", false, BASE_TIME);
        assertEquals(5, calculator.calculateScore(grounded) - calculator.calculateScore(flying));
    }

    @Test
    @DisplayName("explainScore shows every factor and the total")
    void explainScore() throws Exception {
        String text = calculator.explainScore(TestData.injuredBird("INC-0001"));
        assertTrue(text.contains("Condition INJURED +30"), text);
        assertTrue(text.contains("Danger +30"), text);
        assertTrue(text.contains("1 animal(s) +4"), text);
        assertTrue(text.contains("Location risk +20"), text);
        assertTrue(text.contains("BIRD vulnerability +15"), text);
        assertTrue(text.endsWith("= 99 (CRITICAL)"), text);
    }

    @Test
    @DisplayName("A missing incident throws InvalidPriorityException")
    void nullIncident() {
        assertThrows(InvalidPriorityException.class, () -> calculator.assess(null));
        assertThrows(InvalidPriorityException.class, () -> calculator.calculateScore(null));
        assertThrows(InvalidPriorityException.class, () -> calculator.explainScore(null));
    }

    @Test
    @DisplayName("Re-assessing gives the same result (deterministic)")
    void reassessIsStable() throws Exception {
        RescueIncident incident = TestData.trappedSnake("INC-0001");
        calculator.assess(incident);
        calculator.assess(incident);
        assertEquals(65, incident.getPriorityScore());
        assertEquals("HIGH", incident.getPriorityLevel());
    }
}
