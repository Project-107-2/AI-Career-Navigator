package org.career.navigator.controller;

import com.google.gson.Gson;
import org.career.navigator.model.Role;
import org.career.navigator.model.Skill;
import org.career.navigator.repository.RoleRepository;
import org.career.navigator.repository.SkillCatalog;
import org.career.navigator.service.VacancySyncScheduler;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;


/**
 * Эндпоинты ролей, статистики вакансий, планировщика обновлений и словаря синонимов навыков.
 * Работает напрямую с PostgreSQL 18 через JDBC (Database.connect()).
 */
public class RoleController {
  private static final String JSON_UTF8 = "application/json; charset=UTF-8";

  private final Gson gson;
  private final SkillCatalog skillCatalog;
  private final RoleRepository roleRepository;
  private final VacancySyncScheduler scheduler;

  public RoleController(Gson gson, SkillCatalog skills, RoleRepository roles, VacancySyncScheduler scheduler) {
    this.gson = gson;
    this.skillCatalog = skills;
    this.roleRepository = roles;
    this.scheduler = scheduler;
  }

  public void registerRoutes(spark.Service http) {
    // История снимков статистики по датам из PostgreSQL (таблицы role_stats_snapshots)
    http.get("/roles/:id/history", (request, response) -> {
      response.type(JSON_UTF8);
      Long id = parseRoleId(request.params(":id"));
      if (id == null) {
        response.status(400);
        return gson.toJson(Map.of("error", "INVALID_ROLE_ID", "message", "Role id must be a number"));
      }

      Role role = roleRepository.findById(id);
      if (role == null) {
        response.status(404);
        return gson.toJson(Map.of("error", "ROLE_NOT_FOUND", "message", "Role not found"));
      }

      Map<String, Object> result = new LinkedHashMap<>();
      result.put("roleId", role.getId());
      result.put("roleName", role.getName());
      result.put("snapshots", scheduler.getDailySnapshots(id));
      return gson.toJson(result);
    });

    // Статус фонового расписания обновления вакансий и счётчики из PostgreSQL
    http.get("/sync/status", (request, response) -> {
      response.type(JSON_UTF8);
      return gson.toJson(scheduler.getStatus());
    });

    // Ручной запуск внеочередного обновления всех ролей
    http.post("/sync/run", (request, response) -> {
      response.type(JSON_UTF8);
      boolean started = scheduler.triggerAsyncSync();
      response.status(started ? 202 : 200);
      return gson.toJson(Map.of(
          "message", started ? "Background sync started" : "Sync is already running"));
    });

    // Справочник всех навыков из PostgreSQL вместе со списком синонимов
    http.get("/skills/catalog", (request, response) -> {
      response.type(JSON_UTF8);
      List<Map<String, Object>> items = new ArrayList<>();
      for (Skill skill : skillCatalog.all()) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", skill.getId());
        item.put("name", skill.getName());
        item.put("description", skill.getDescription());
        item.put("synonyms", skillCatalog.synonymsOf(skill.getId()));
        items.add(item);
      }
      return gson.toJson(Map.of("skills", items));
    });

    // Нормализация синонима к каноническому навыку: GET /skills/normalize?q=постгрес
    http.get("/skills/normalize", (request, response) -> {
      response.type(JSON_UTF8);
      String q = request.queryParams("q");
      if (q == null || q.isBlank()) {
        response.status(400);
        return gson.toJson(
            Map.of("error", "MISSING_QUERY", "message", "Query parameter 'q' is required"));
      }
      Optional<Skill> skill = skillCatalog.normalize(q);
      if (skill.isEmpty()) {
        response.status(404);
        return gson.toJson(
            Map.of("error", "SKILL_NOT_FOUND", "message", "Skill not found in synonym dictionary"));
      }
      return gson.toJson(skill.get());
    });
  }

  private static Long parseRoleId(String raw) {
    try {
      return Long.parseLong(raw);
    } catch (NumberFormatException e) {
      return null;
    }
  }
}
