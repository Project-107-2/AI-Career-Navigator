package org.career.navigator.integration;

import org.career.navigator.dto.QuizQuestion;
import java.util.List;
import java.util.ServiceLoader;

public interface LearningAssistant {
    List<QuizQuestion> questions(String skill,String difficulty);
    String advice(List<String> nextSkills);

    static LearningAssistant configured() {
        return ServiceLoader.load(LearningAssistant.class).findFirst().orElseGet(Unconfigured::new);
    }

    final class Unconfigured implements LearningAssistant {
        public List<QuizQuestion> questions(String skill,String difficulty) {
            throw new IllegalStateException("Question generation is not configured");
        }

        public String advice(List<String> nextSkills) {
            throw new IllegalStateException("Recommendations are not configured");
        }
    }
}
