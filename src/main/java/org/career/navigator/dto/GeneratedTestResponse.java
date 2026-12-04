package org.career.navigator.dto;

import java.util.List;

public record GeneratedTestResponse(
    String testId,
    Long skillId,
    String skillName,
    String difficulty,
    List<PublicQuestion> questions
) {
    public record PublicQuestion(
        int index,
        String question,
        List<String> options
    ) {}
}
