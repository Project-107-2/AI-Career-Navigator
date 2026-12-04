package org.career.navigator.dto;

public record TestSubmitResult(
    String testId,
    Long skillId,
    String skillName,
    String difficulty,
    int totalQuestions,
    int correctAnswers,
    boolean passed,
    int confirmedLevel,
    int bestLevel,
    double score,
    double maxScore,
    double percentage
) {}
