package org.career.navigator.dto;

import java.util.List;

public record GeneratedTestResponse(
    String testId,
    Long skillId,
    String skillName,
    String difficulty,
    List<PublicQuestion> questions,
    double maxScore
) {
    public GeneratedTestResponse {
        questions = List.copyOf(questions);
    }

    public record PublicQuestion(
        int index,
        String question,
        List<String> options,
        String difficulty,
        double points
    ) {
        public PublicQuestion {
            options = List.copyOf(options);
        }
    }
}
