package com.wholesale.oms.app;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.util.Optional;

/**
 * Safe console input reader that never throws on malformed input or EOF.
 */
public class InputReader {

    private final BufferedReader in;
    private final PrintWriter out;

    public InputReader(BufferedReader in, PrintWriter out) {
        this.in = in;
        this.out = out;
    }

    public Optional<String> readLine(String prompt) {
        out.print(prompt);
        out.flush();
        try {
            String line = in.readLine();
            return Optional.ofNullable(line);
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    public Optional<String> readRequiredString(String prompt) {
        while (true) {
            Optional<String> raw = readLine(prompt);
            if (raw.isEmpty()) {
                return Optional.empty();
            }
            String trimmed = raw.get().trim();
            if (!trimmed.isEmpty()) {
                return Optional.of(trimmed);
            }
            out.println("  Value cannot be blank. Please try again.");
        }
    }

    public Optional<String> readOptionalString(String prompt) {
        return readLine(prompt).map(String::trim);
    }

    public Optional<Integer> readInt(String prompt, int min, int max) {
        while (true) {
            Optional<String> raw = readLine(prompt);
            if (raw.isEmpty()) {
                return Optional.empty();
            }
            String trimmed = raw.get().trim();
            try {
                int val = Integer.parseInt(trimmed);
                if (val < min || val > max) {
                    out.println("  Please enter a whole number between " + min + " and " + max + ".");
                    continue;
                }
                return Optional.of(val);
            } catch (NumberFormatException e) {
                out.println("  Invalid integer '" + trimmed + "'. Please enter a valid number.");
            }
        }
    }

    public Optional<Long> readLong(String prompt, long min) {
        while (true) {
            Optional<String> raw = readLine(prompt);
            if (raw.isEmpty()) {
                return Optional.empty();
            }
            String trimmed = raw.get().trim();
            try {
                long val = Long.parseLong(trimmed);
                if (val < min) {
                    out.println("  Please enter a number >= " + min + ".");
                    continue;
                }
                return Optional.of(val);
            } catch (NumberFormatException e) {
                out.println("  Invalid number '" + trimmed + "'. Please try again.");
            }
        }
    }

    public Optional<BigDecimal> readMoney(String prompt, boolean allowZero) {
        while (true) {
            Optional<String> raw = readLine(prompt);
            if (raw.isEmpty()) {
                return Optional.empty();
            }
            String trimmed = raw.get().trim();
            try {
                BigDecimal val = new BigDecimal(trimmed);
                int cmp = val.compareTo(BigDecimal.ZERO);
                if (allowZero ? cmp < 0 : cmp <= 0) {
                    out.println("  Amount must be " + (allowZero ? "0 or greater." : "greater than 0."));
                    continue;
                }
                if (val.stripTrailingZeros().scale() > 2) {
                    out.println("  Amount can have at most 2 decimal places.");
                    continue;
                }
                return Optional.of(val);
            } catch (NumberFormatException e) {
                out.println("  Invalid decimal amount '" + trimmed + "'. Example: 24.50");
            }
        }
    }

    public boolean readYesNo(String prompt) {
        while (true) {
            Optional<String> raw = readLine(prompt + " [y/n]: ");
            if (raw.isEmpty()) {
                return false;
            }
            String ans = raw.get().trim().toLowerCase();
            if ("y".equals(ans) || "yes".equals(ans)) {
                return true;
            }
            if ("n".equals(ans) || "no".equals(ans)) {
                return false;
            }
            out.println("  Please enter 'y' or 'n'.");
        }
    }
}
