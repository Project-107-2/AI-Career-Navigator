package org.career.navigator.dto;

import java.util.List;
import java.util.Set;

/** Internal question. Never serialize this record directly to a test participant. */
public record TestQuestion(
    String question,
    List<String> options,
    int correctIndex,
    String difficulty
) {
    public TestQuestion {
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("Question is required");
        }
        if (options == null || options.size() != 4
            || options.stream().anyMatch(s -> s == null || s.isBlank())
            || options.stream().distinct().count() != 4) {
            throw new IllegalArgumentException("Exactly four distinct non-empty options are required");
        }
        if (correctIndex < 0 || correctIndex > 3) {
            throw new IllegalArgumentException("Correct index must be between 0 and 3");
        }
        if (difficulty == null || !Set.of("easy", "medium", "hard").contains(difficulty)) {
            throw new IllegalArgumentException("Question difficulty must be easy, medium or hard");
        }
        options = List.copyOf(options);
    }

    /** Compatibility for existing callers that create a uniform medium question. */
    public TestQuestion(String question, List<String> options, int correctIndex) {
        this(question, options, correctIndex, "medium");
    }

    public int halfPointUnits() {
        return switch (difficulty) {
            case "easy" -> 2;
            case "medium" -> 3;
            case "hard" -> 5;
            default -> throw new IllegalStateException("Invalid question difficulty");
        };
    }

    public double points() {
        return halfPointUnits() / 2.0;
    }
}
