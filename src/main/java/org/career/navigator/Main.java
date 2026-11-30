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
    public static void main(String[] args) {
        Service http = Service.ignite().port(4567);
        start(http, new TrudvsemClient(new SkillCatalog()));
        System.out.println("Server started on http://localhost:4567");
    }

    static void start(Service http, TrudvsemClient vacancies) {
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
        http.get("/health", (req, res) -> gson.toJson(java.util.Map.of("status", "ok")));
        http.before((req, res) -> {
            res.type("application/json");
            res.header("Access-Control-Allow-Origin", "*");
            res.header("Access-Control-Allow-Methods", "GET, POST, PUT, OPTIONS");
            res.header("Access-Control-Allow-Headers", "Content-Type, Authorization");
        });
        http.options("/*", (req, res) -> "");
        var roles = new RoleRepository();
        var accounts = new AccountService(new AccountRepository(), roles, new JWTService());
        new AccountController(accounts, gson).registerRoutes(http);
        var stats = new RoleStatsService(roles, vacancies, new StatsService());
        new CatalogController(gson, roles, stats).registerRoutes(http);
        http.awaitInitialization();
    }
}
