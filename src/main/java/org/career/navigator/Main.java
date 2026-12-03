package org.career.navigator;

import spark.Service;
import com.google.gson.Gson;
import org.career.navigator.controller.AccountController;
import org.career.navigator.controller.CatalogController;
import org.career.navigator.repository.*;
import org.career.navigator.service.*;
import org.career.navigator.integration.TrudvsemClient;
import org.career.navigator.security.JWTService;

public class Main {
    public static void main(String[] args) throws Exception {
        Service http = Service.ignite().port(4567);
        start(http, null);
        System.out.println("Server started on http://localhost:4567");
    }

    static void start(Service http, TrudvsemClient vacancies) throws java.sql.SQLException {
        var assistant=org.career.navigator.integration.LearningAssistant.configured();
        start(http,vacancies,assistant);
    }

    static void start(Service http,TrudvsemClient vacancies,org.career.navigator.integration.LearningAssistant assistant)
            throws java.sql.SQLException {
        Gson gson = new com.google.gson.GsonBuilder().serializeNulls().create();
        http.exception(IllegalArgumentException.class, (e, req, res) -> {
            res.status(400);
            res.body(gson.toJson(java.util.Map.of("message", e.getMessage())));
        });
        http.exception(com.google.gson.JsonParseException.class, (e, req, res) -> {
            res.status(400);
            res.body(gson.toJson(java.util.Map.of("message", "Invalid JSON")));
        });
        http.exception(java.sql.SQLException.class, (e, req, res) -> {
            res.status(500);
            res.body(gson.toJson(java.util.Map.of("message", "Database operation failed")));
        });
        http.exception(java.util.NoSuchElementException.class,(e,req,res)->{
            res.status(404); res.body(gson.toJson(java.util.Map.of("message",e.getMessage())));
        });
        http.exception(IllegalStateException.class,(e,req,res)->{
            res.status(503); res.body(gson.toJson(java.util.Map.of("message","Service temporarily unavailable")));
        });
        http.get("/health", (req, res) -> gson.toJson(java.util.Map.of("status", "ok")));
        http.before((req, res) -> {
            res.type("application/json");
            res.header("Access-Control-Allow-Origin", "*");
            res.header("Access-Control-Allow-Methods", "GET, POST, PUT, OPTIONS");
            res.header("Access-Control-Allow-Headers", "Content-Type, Authorization");
        });
        http.options("/*", (req, res) -> "");
        var roles = new ProfileCatalogRepository();
        var accounts = new AccountService(new AccountRepository(), roles, new JWTService());
        new AccountController(accounts, gson).registerRoutes(http);
        var skills=SkillCatalog.fromDatabase();
        var marketRoles=RoleRepository.fromDatabase(skills);
        var client=vacancies==null ? new TrudvsemClient(skills) : vacancies;
        var scheduler=vacancies==null
            ? new VacancySyncScheduler(marketRoles,client,new StatsService(),new PostgresVacancyRepository())
            : new VacancySyncScheduler(marketRoles,new StatsService(),
            role -> client.search(role.getName(),100),new PostgresVacancyRepository(),2000,
            java.time.Duration.ofHours(6).toMillis(),250);
        if (vacancies==null) {
            scheduler.start();
            Runtime.getRuntime().addShutdownHook(new Thread(scheduler::stop));
        }
        new org.career.navigator.controller.RoleController(gson,skills,marketRoles,scheduler).registerRoutes(http);
        new org.career.navigator.controller.LearningController(gson,skills,assistant).registerRoutes(http);
        var stats = new RoleStatsService(marketRoles,scheduler);
        new CatalogController(gson, roles, stats).registerRoutes(http);
        http.awaitInitialization();
    }
}
