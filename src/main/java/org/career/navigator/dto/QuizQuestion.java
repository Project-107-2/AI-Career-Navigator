package org.career.navigator.dto;

import java.util.List;

public record QuizQuestion(String prompt,List<String> options,int answer) {
    public QuizQuestion {
        if (prompt==null || prompt.isBlank() || options==null || options.size()!=4
                || options.stream().anyMatch(s->s==null || s.isBlank())
                || options.stream().distinct().count()!=4 || answer<0 || answer>3)
            throw new IllegalArgumentException("Invalid generated question");
    }
}
