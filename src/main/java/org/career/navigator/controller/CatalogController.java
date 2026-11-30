package org.career.navigator.controller;

import com.google.gson.Gson;
import org.career.navigator.service.*;
import org.career.navigator.repository.RoleRepository;
import spark.*;
import java.util.Map;

public class CatalogController {
    private final Gson gson;
    private final RoleRepository roles;
    private final ProgressService progress;
    private final RoleStatsService stats;

    public CatalogController(Gson gson, RoleRepository roles, RoleStatsService stats) {
        this.gson = gson;
        this.roles = roles;
        this.progress = new ProgressService(roles);
        this.stats = stats;
    }

    public void registerRoutes(Service http) {
        http.get("/skills", (req, res) -> gson.toJson(Map.of("skills", roles.skills())));
        http.get("/roles", (req, res) -> gson.toJson(Map.of("roles", roles.roles())));
        http.get("/roles/:id", (req, res) -> result(roles.detail(id(req.params(":id")))));
        http.get("/roles/:id/stats", (req, res) -> result(stats.find(id(req.params(":id")))));
        http.get("/match", (req, res) -> result(progress.match(req.attribute("email"), id(req.queryParams("roleId")))));
    }

    private long id(String raw) {
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Role id must be a number");
        }
    }

    private String result(Object roleData) {
        if (roleData == null) throw Spark.halt(404, gson.toJson(Map.of("message","Role not found")));
        return gson.toJson(roleData);
    }
}
