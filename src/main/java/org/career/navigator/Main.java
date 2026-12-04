package org.career.navigator;

import spark.Service;
import com.google.gson.Gson;
import org.career.navigator.controller.*;
import org.career.navigator.repository.*;
import org.career.navigator.service.*;
import org.career.navigator.integration.TrudvsemClient;
import org.career.navigator.integration.LearningAssistant;
import org.career.navigator.security.JWTService;

public class Main {
    public static void main(String[] args) {
        try {
            Service http = Service.ignite().port(4567);
            start(http, null);
            System.out.println("Server started on http://localhost:4567");
        } catch (Exception exception) {
            exception.printStackTrace();
            System.exit(1);
        }
    }

    static void start(Service http, TrudvsemClient vacancies)
        throws java.sql.SQLException {
        start(http, vacancies, LearningAssistant.configured());
    }

    static void start(Service http, TrudvsemClient vacancies,
        LearningAssistant assistant)
        throws java.sql.SQLException {
        start(http, vacancies, assistant, null);
    }

    // Tests can supply fixed questions without calling a real Ollama server.
    // Normal startup goes through the overload above and uses the configured client.
    static void start(Service http, TrudvsemClient vacancies,
        LearningAssistant assistant, SkillTestService testService)
        throws java.sql.SQLException {
        Gson gson = new com.google.gson.GsonBuilder()
            .serializeNulls().create();

        var jwtService = new JWTService();
        var roles = new ProfileCatalogRepository();
        var accounts = new AccountService(
            new AccountRepository(), roles, jwtService);

        var skills = SkillCatalog.fromDatabase();
        var marketRoles = RoleRepository.fromDatabase(skills);
        var client = vacancies == null
            ? new TrudvsemClient(skills) : vacancies;

        var scheduler = vacancies == null
            ? new VacancySyncScheduler(
            marketRoles, client, new StatsService(),
            new PostgresVacancyRepository())
            : new VacancySyncScheduler(
                marketRoles, new StatsService(),
                role -> client.search(role.getName(), 100),
                new PostgresVacancyRepository(), 2000,
                java.time.Duration.ofHours(6).toMillis(), 250);

        var stats = new RoleStatsService(marketRoles, scheduler);

        var accountController = new AccountController(accounts, gson);
        var roleController = new RoleController(
            gson, skills, marketRoles, scheduler);
        var learningController = new LearningController(
            gson, skills, assistant);
        var catalogController = new CatalogController(gson, roles, stats);
        var testController = testService == null
            ? new TestController(gson, jwtService)
            : new TestController(gson, jwtService, skills, testService);

        http.exception(IllegalArgumentException.class, (e, req, res) -> {
            res.status(400);
            res.body(gson.toJson(java.util.Map.of(
                "message", e.getMessage())));
        });

        http.exception(com.google.gson.JsonParseException.class, (e, req, res) -> {
            res.status(400);
            res.body(gson.toJson(java.util.Map.of(
                "message", "Invalid JSON")));
        });

        http.exception(java.sql.SQLException.class, (e, req, res) -> {
            res.status(500);
            res.body(gson.toJson(java.util.Map.of(
                "message", "Database operation failed")));
        });

        http.exception(java.util.NoSuchElementException.class, (e, req, res) -> {
            res.status(404);
            res.body(gson.toJson(java.util.Map.of(
                "message", e.getMessage())));
        });

        http.exception(IllegalStateException.class, (e, req, res) -> {
            res.status(503);
            res.body(gson.toJson(java.util.Map.of(
                "message", "Service temporarily unavailable")));
        });

        http.before((req, res) -> {
            res.type("application/json");
            res.header("Access-Control-Allow-Origin", "*");
            res.header("Access-Control-Allow-Methods", "GET, POST, PUT, OPTIONS");
            res.header("Access-Control-Allow-Headers", "Content-Type, Authorization");
        });

        http.options("/*", (req, res) -> "");

        accountController.registerRoutes(http);
        roleController.registerRoutes(http);
        learningController.registerRoutes(http);
        catalogController.registerRoutes(http);
        testController.registerRoutes(http);

        http.get("/health", (req, res) ->
            gson.toJson(java.util.Map.of("status", "ok")));

        http.awaitInitialization();

        if (vacancies == null) {
            scheduler.start();
            Runtime.getRuntime().addShutdownHook(
                new Thread(scheduler::stop));
        }
    }
}
