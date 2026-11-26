package UI;

import Exceptions.RescueSystemException;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Scanner;

/**
 * Wraps a Scanner so the rest of the console never reads raw input.
 *
 * Every method keeps asking until the input is valid, so a typo never crashes the program
 * or sends the user back to the main menu. The model classes still validate everything themselves.
 */
public class InputHelper {
    // Converts one line of text into a value, or throws with a message saying what is wrong, Lets a model class do the checking.
    @FunctionalInterface
    public interface Parser<T> {
        T parse(String text) throws RescueSystemException;
    }

    // Thrown when there is no more input, Unchecked, so it travels straight up to ConsoleMenu, which saves and exits.
    public static class InputClosedException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public InputClosedException() {
            super("No more input.");
        }
    }

    private static final String LIST_SEPARATORS = "[,;]";

    private final Scanner scanner;

    public InputHelper(Scanner scanner) {
        if (scanner == null) {
            throw new IllegalArgumentException("A Scanner is required.");
        }
        this.scanner = scanner;
    }

    // ---- Text ----
    // Reads one line, trimmed. May be empty.
    public String readLine(String prompt) {
        System.out.print(prompt);
        try {
            return scanner.nextLine().trim();
        }
        catch (NoSuchElementException | IllegalStateException e) {
            throw new InputClosedException();
        }
    }

    // Re-prompts until something other than blank is typed.
    public String readNonBlank(String prompt) {
        while (true) {
            String text = readLine(prompt);
            if (!text.isEmpty()) {
                return text;
            }
            printError("This field is required.");
        }
    }

    // Returns the default when the user just presses Enter.
    public String readOptional(String prompt, String defaultValue) {
        String text = readLine(prompt);
        return text.isEmpty() ? defaultValue : text;
    }

    // ---- Numbers ----
    // Re-prompts on non-numbers (NumberFormatException) and on values outside min..max.
    public int readInt(String prompt, int min, int max) {
        while (true) {
            String text = readLine(prompt);
            try {
                int value = Integer.parseInt(text);
                if (value >= min && value <= max) {
                    return value;
                }
                printError("Please enter a number from " + min + " to " + max + ".");
            }
            catch (NumberFormatException e) {
                printError("'" + text + "' is not a whole number.");
            }
        }
    }

    // ---- Yes / No ----
    public boolean readYesNo(String prompt) {
        while (true) {
            String text = readLine(prompt + " (y/n): ").toUpperCase();
            switch (text) {
                case "Y": case "YES":
                    return true;
                case "N": case "NO":
                    return false;
                default:
                    printError("Please answer y or n.");
            }
        }
    }

    // Enter alone gives the default; shows it as [Y/n] or [y/N].
    public boolean readYesNo(String prompt, boolean defaultValue) {
        while (true) {
            String text = readLine(prompt + (defaultValue ? " [Y/n]: " : " [y/N]: ")).toUpperCase();
            switch (text) {
                case "":
                    return defaultValue;
                case "Y": case "YES":
                    return true;
                case "N": case "NO":
                    return false;
                default:
                    printError("Please answer y or n.");
            }
        }
    }

    // ---- Choosing From A List ----
    // Prints the options numbered from 1 and accepts either the number or the text itself
    public String readChoice(String prompt, List<String> options) {
        if (options == null || options.isEmpty()) {
            throw new IllegalArgumentException("readChoice needs at least one option.");
        }
        for (int i = 0; i < options.size(); i++) {
            System.out.println("  " + (i + 1) + ". " + options.get(i));
        }
        while (true) {
            String text = readLine(prompt);
            try {
                int number = Integer.parseInt(text);
                if (number >= 1 && number <= options.size()) {
                    return options.get(number - 1);
                }
            }
            catch (NumberFormatException e) {
                String code = toCode(text);
                for (String option : options) {
                    if (toCode(option).equals(code)) {
                        return option;
                    }
                }
            }
            printError("Choose 1-" + options.size() + " or type one of: " + String.join(", ", options) + ".");
        }
    }

    // ---- Validated Values ----
    /**
     * Reads a line and hands it to the parser. If the parser throws, its message is shown
     * and the user is asked again. This is how the console reuses the model's own validation.
     */
    public <T> T readValidated(String prompt, Parser<T> parser) {
        while (true) {
            String text = readLine(prompt);
            try {
                return parser.parse(text);
            }
            catch (RescueSystemException e) {
                printError(e.getMessage());
            }
        }
    }

    // Reads a comma or semicolon separated list, Every item is passed to the parser; if any item is invalid the whole list is asked again.
    public <T> List<T> readList(String prompt, boolean allowEmpty, Parser<T> parser) {
        while (true) {
            String text = readLine(prompt);
            if (text.isEmpty()) {
                if (allowEmpty) {
                    return new ArrayList<>();
                }
                printError("Enter at least one value.");
                continue;
            }
            List<T> values = new ArrayList<>();
            try {
                for (String item : text.split(LIST_SEPARATORS)) {
                    if (!item.isBlank()) {
                        values.add(parser.parse(item.trim()));
                    }
                }
                if (values.isEmpty() && !allowEmpty) {
                    printError("Enter at least one value.");
                    continue;
                }
                return values;
            }
            catch (RescueSystemException e) {
                printError(e.getMessage());
            }
        }
    }

    // ---- Output Helpers ----
    public void printError(String message) {
        System.out.println("  ! " + message);
    }

    public void pause() {
        readLine("Press Enter to continue...");
    }

    private static String toCode(String text) {
        return text.trim().toUpperCase().replaceAll("[\\s-]+", "_");
    }
}