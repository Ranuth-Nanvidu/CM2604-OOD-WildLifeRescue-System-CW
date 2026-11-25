package Service;

import Exceptions.InvalidPriorityException;
import Model.Animal.Animal;
import Model.RescueIncident;
import Util.Constants;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Calculates an incident's priority score and level.
 *
 * Score = condition points
 *       + immediate danger bonus
 *       + animal count points
 *       + location / environmental risk bonus
 *       + animal vulnerability
 *
 * Level: score >= 70 CRITICAL, >= 50 HIGH, >= 30 MEDIUM, otherwise LOW.
 */
public class PriorityCalculator {

    // ---- Score -> level thresholds ----
    public static final int CRITICAL_THRESHOLD = 70;
    public static final int HIGH_THRESHOLD = 50;
    public static final int MEDIUM_THRESHOLD = 30;

    // ---- Factor weights ----
    private static final Map<String, Integer> CONDITION_POINTS = Map.of(
            Constants.INJURED, 30,
            Constants.TRAPPED, 25,
            Constants.ABANDONED, 20,
            Constants.DISPLACED, 10);

    private static final int IMMEDIATE_DANGER_POINTS = 30;
    private static final int POINTS_PER_ANIMAL = 4;
    private static final int MAX_COUNTED_ANIMALS = 5;   // caps the count factor at 20 points
    private static final int LOCATION_RISK_POINTS = 20;

    // Words in a location that suggest a dangerous environment for the animal.
    public static final List<String> HIGH_RISK_KEYWORDS =
            List.of("road", "highway", "construction", "river", "rooftop");

    private static final Pattern HIGH_RISK_PATTERN = Pattern.compile(
            "\\b(" + String.join("|", HIGH_RISK_KEYWORDS) + ")", Pattern.CASE_INSENSITIVE);

    // Calculates the score, converts it to a level and stores both on the incident.
    public void assess(RescueIncident incident) throws InvalidPriorityException {
        int score = calculateScore(incident);
        incident.setPriority(score, classify(score));
    }

    public int calculateScore(RescueIncident incident) throws InvalidPriorityException {
        Animal animal = requireAnimal(incident);

        int score = getConditionPoints(incident.getCondition())
                + getDangerPoints(incident.isImmediateDanger())
                + getCountPoints(animal.getCount())
                + getLocationPoints(incident.getLocation())
                + animal.getVulnerabilityScore(); // runs the Bird/Mammal/Reptile/Amphibian version

        if (score < 0) {
            throw new InvalidPriorityException("Priority score cannot be negative, but got " + score);
        }
        return score;
    }

    // Converts a score into a priority level.
    public String classify(int score) throws InvalidPriorityException {
        if (score < 0) {
            throw new InvalidPriorityException("Priority score cannot be negative, but got " + score);
        }
        if (score >= CRITICAL_THRESHOLD) {
            return Constants.CRITICAL;
        }
        if (score >= HIGH_THRESHOLD) {
            return Constants.HIGH;
        }
        if (score >= MEDIUM_THRESHOLD) {
            return Constants.MEDIUM;
        }
        return Constants.LOW;
    }

    // Builds a readable breakdown of the score.
    public String explainScore(RescueIncident incident) throws InvalidPriorityException {
        Animal animal = requireAnimal(incident);
        int score = calculateScore(incident);

        return "Condition " + incident.getCondition() + " +" + getConditionPoints(incident.getCondition())
                + " | Danger +" + getDangerPoints(incident.isImmediateDanger())
                + " | " + animal.getCount() + " animal(s) +" + getCountPoints(animal.getCount())
                + " | Location risk +" + getLocationPoints(incident.getLocation())
                + " | " + animal.getCategory() + " vulnerability +" + animal.getVulnerabilityScore()
                + " = " + score + " (" + classify(score) + ")";
    }

    // ---- Individual factors ----
    public int getConditionPoints(String condition) throws InvalidPriorityException {
        if (condition == null || condition.isBlank()) {
            throw new InvalidPriorityException("Condition is required to calculate priority.");
        }
        Integer points = CONDITION_POINTS.get(condition.trim().toUpperCase());
        if (points == null) {
            throw new InvalidPriorityException("Unknown condition '" + condition
                    + "'. Valid conditions are " + Constants.VALID_CONDITIONS + ".");
        }
        return points;
    }

    public int getDangerPoints(boolean immediateDanger) {
        if (immediateDanger) {
            return IMMEDIATE_DANGER_POINTS;
        }
        return 0;
    }

    // More animals means a bigger rescue, but the factor is capped so count alone can't dominate.
    public int getCountPoints(int count) {
        return Math.min(Math.max(count, 0), MAX_COUNTED_ANIMALS) * POINTS_PER_ANIMAL;
    }

    public int getLocationPoints(String location) {
        if (isHighRiskLocation(location)) {
            return LOCATION_RISK_POINTS;
        }
        return 0;
    }

    public boolean isHighRiskLocation(String location) {
        return location != null && HIGH_RISK_PATTERN.matcher(location).find();
    }

    private Animal requireAnimal(RescueIncident incident) throws InvalidPriorityException {
        if (incident == null) {
            throw new InvalidPriorityException("Cannot calculate priority for a missing incident.");
        }
        if (incident.getAnimal() == null) {
            throw new InvalidPriorityException("Incident " + incident.getIncidentId()
                    + " has no animal details, so its priority cannot be calculated.");
        }
        return incident.getAnimal();
    }
}