package org.career.navigator.controller;

import com.google.gson.Gson;
import org.career.navigator.service.*;
import org.career.navigator.repository.PostgresVacancyRepository;
import org.career.navigator.repository.ProfileCatalogRepository;
import spark.*;
import java.util.Map;

public class CatalogController {
    private final Gson gson;
    private final ProfileCatalogRepository roles;
    private final PostgresVacancyRepository vacancies = new PostgresVacancyRepository();
    private final ProgressService progress;
    private final RoleStatsService stats;

    public CatalogController(Gson gson, ProfileCatalogRepository roles, RoleStatsService stats) {
        this.gson = gson;
        this.roles = roles;
        this.progress = new ProgressService(roles);
        this.stats = stats;
    }

    public void registerRoutes(Service http) {
        http.get("/skills", (req, res) -> gson.toJson(Map.of("skills", roles.skills())));
        http.get("/roles", (req, res) -> {
            String category=req.queryParams("category");
            var list=roles.roles().stream().filter(role -> category==null || category.isBlank()
                    || category.equalsIgnoreCase((String)role.get("category"))).toList();
            return gson.toJson(Map.of("roles",list));
        });
        http.get("/roles/:id", (req, res) -> result(roles.detail(id(req.params(":id")))));
        http.get("/roles/:id/stats", (req, res) -> result(stats.find(id(req.params(":id")))));
        http.get("/roles/:id/vacancies", (req, res) -> {
            long roleId = id(req.params(":id"));
            return result(roles.findById(roleId) == null ? null
                : Map.of("roleId", roleId, "vacancies", vacancies.latestByRole(roleId)));
        });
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
