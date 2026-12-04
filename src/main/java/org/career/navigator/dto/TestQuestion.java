package org.career.navigator.dto;

import java.util.List;

public record TestQuestion(
    String question,
    List<String> options,
    int correctIndex
) {}
