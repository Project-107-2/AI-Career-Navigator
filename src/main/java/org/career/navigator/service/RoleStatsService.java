package org.career.navigator.service;

import org.career.navigator.repository.RoleRepository;
import org.career.navigator.dto.RoleStats;
import java.io.IOException;

public class RoleStatsService {
    private final RoleRepository roles;
    private final VacancySyncScheduler scheduler;

    public RoleStatsService(RoleRepository roles, VacancySyncScheduler scheduler) {
        this.roles=roles;
        this.scheduler=scheduler;
    }

    public RoleStats find(long id) throws IOException, InterruptedException {
        var role=roles.findById(id);
        return role==null ? null : scheduler.getOrFetchStats(role);
    }
}
