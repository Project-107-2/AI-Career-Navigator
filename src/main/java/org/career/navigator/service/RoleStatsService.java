package org.career.navigator.service;

import org.career.navigator.repository.RoleRepository;
import org.career.navigator.model.Role;
import org.career.navigator.model.Vacancy;
import org.career.navigator.integration.TrudvsemClient;
import org.career.navigator.dto.RoleStats;
import java.io.IOException;
import java.util.Map;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public class RoleStatsService {
    private final RoleRepository roles;
    private final TrudvsemClient client;
    private final StatsService stats;
    private final Map<Long, List<Vacancy>> cache = new ConcurrentHashMap<>();

    public RoleStatsService(RoleRepository roles, TrudvsemClient client, StatsService stats) {
        this.roles = roles;
        this.client = client;
        this.stats = stats;
    }

    public RoleStats find(long id) throws IOException, InterruptedException, java.sql.SQLException {
        Role role = roles.findById(id);
        if (role == null) {
            return null;
        }
        List<Vacancy> vacancies = cache.get(id);
        if (vacancies == null) {
            vacancies = client.search(role.getName(), 100);
            cache.put(id, vacancies);
        }
        return stats.compute(role, vacancies);
    }
}
