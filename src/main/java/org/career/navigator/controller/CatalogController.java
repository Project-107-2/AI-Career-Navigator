package org.career.navigator.controller;

import org.career.navigator.service.RoleStatsService;
import org.career.navigator.dto.RoleStats;
import com.google.gson.Gson;
import spark.Service;
import java.util.List;
import java.util.Map;

public class CatalogController {
    private final RoleStatsService stats;
    private final Gson gson;

    public CatalogController(RoleStatsService stats, Gson gson) {
        this.stats = stats;
        this.gson = gson;
    }

    public void registerRoutes(Service http) {
        http.get("/skills", (req, res) -> gson.toJson(Map.of("skills",
                List.of("Java", "Spring", "PostgreSQL", "Kafka"))));
        http.get("/roles/:id/stats", (req, res) -> {
            long id;
            try {
                id = Long.parseLong(req.params(":id"));
            } catch (NumberFormatException e) {
                res.status(400);
                return gson.toJson(Map.of("message", "Role id must be a number"));
            }
            RoleStats result = stats.find(id);
            if (result == null) {
                res.status(404);
                return gson.toJson(Map.of("message", "Role not found"));
            }
            return gson.toJson(result);
        });
    }
}
