package org.career.navigator.controller;

import com.google.gson.Gson;
import org.career.navigator.integration.LearningAssistant;
import org.career.navigator.repository.AccountRepository;
import org.career.navigator.repository.LearningRepository;
import org.career.navigator.repository.SkillCatalog;
import org.career.navigator.service.LearningService;
import org.career.navigator.service.SkillGraphService;
import spark.Service;

import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;

/** Learning resources and progress. AI tests are registered by TestController. */
public class LearningController {
    private final Gson gson;
    private final LearningRepository data;
    private final LearningService learning;
    private final SkillCatalog skills;
    private final LearningAssistant assistant;

    public LearningController(Gson gson, SkillCatalog skills, LearningAssistant assistant) {
        this.gson = gson;
        this.skills = skills;
        this.assistant = assistant;
        this.data = new LearningRepository();
        this.learning = new LearningService(data, new AccountRepository());
    }

    public void registerRoutes(Service http) {
        http.get("/materials", (request, response) -> gson.toJson(Map.of(
            "materials", data.materials(
                request.queryParams("skillId") == null
                    ? null : Integer.valueOf(request.queryParams("skillId")),
                Objects.toString(request.queryParams("q"), ""),
                request.queryParams("format")))));

        var graph = new SkillGraphService(skills, data);
        http.get("/skills/graph", (request, response) -> gson.toJson(graph.graph()));

        http.get("/learning/skills/:id", (request, response) -> {
            int id = Integer.parseInt(request.params(":id"));
            var skill = skills.findById((long) id)
                .orElseThrow(() -> new NoSuchElementException("Skill not found"));
            return gson.toJson(learning.card(request.attribute("email"), skill));
        });

        http.get("/plan", (request, response) ->
            gson.toJson(learning.plan(request.attribute("email"))));

        http.get("/market/compare", (request, response) -> gson.toJson(Map.of(
            "roles", learning.compare(request.attribute("email")))));

        http.get("/dashboard", (request, response) ->
            gson.toJson(learning.dashboard(request.attribute("email"))));

        http.get("/recommendation", (request, response) -> gson.toJson(Map.of(
            "advice", assistant.advice(learning.nextSkills(request.attribute("email"))))));
    }
}
