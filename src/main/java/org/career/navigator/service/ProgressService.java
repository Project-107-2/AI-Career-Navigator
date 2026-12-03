package org.career.navigator.service;

import org.career.navigator.model.*;
import org.career.navigator.dto.MatchResult;
import org.career.navigator.repository.ProfileCatalogRepository;
import java.sql.SQLException;
import java.util.ArrayList;

public class ProgressService {
    private final ProfileCatalogRepository roles;
    public ProgressService(ProfileCatalogRepository roles) { this.roles = roles; }

    public MatchResult match(String email, long id) throws SQLException {
        Role role = roles.findById(id);
        if (role == null) return null;
        var assessments = new ArrayList<UserSkillAssessment>();
        var tests = new ArrayList<SkillTestResult>();
        long userId = 0;
        for (var row : roles.progress(email, id)) {
            userId = ((Number) row.get("user_id")).longValue();
            Skill skill = new Skill(((Number) row.get("id")).longValue(), (String) row.get("name"), "");
            role.getSkills().add(new RoleSkill(skill, (Integer) row.get("required_level")));
            if (row.get("level") != null)
                assessments.add(new UserSkillAssessment(userId, skill, (Integer) row.get("level")));
            if (row.get("confirmed") != null)
                tests.add(new SkillTestResult(userId, skill, 100, 100, true, (Integer) row.get("confirmed")));
        }
        return new MatchService().calculateMatch(userId, role, assessments, tests);
    }
}
