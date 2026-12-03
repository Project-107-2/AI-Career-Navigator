package org.career.navigator.service;

import org.career.navigator.repository.*;
import java.sql.SQLException;
import java.util.*;

public class LearningService {
    private final LearningRepository learning;
    private final AccountRepository accounts;
    public LearningService(LearningRepository learning, AccountRepository accounts) {
        this.learning=learning;
        this.accounts=accounts;
    }

    public Map<String,Object> plan(String email) throws SQLException {
        var profile=accounts.profile(email);
        if (profile==null || profile.get("targetRoleId")==null)
            throw new IllegalArgumentException("Select a target role in your profile");
        int role=(Integer)profile.get("targetRoleId");
        var steps=learning.steps(email,role);
        int total=0, earned=0, remaining=0, nextGain=0, minutes=0;
        for (var step:steps) {
            int required=(Integer)step.get("requiredLevel");
            int current=(Integer)step.get("currentLevel");
            int gap=Math.max(0,required-current);
            int skill=(Integer)step.get("skillId");
            var materials=learning.materials(skill,"",null);
            step.put("materials",materials);
            step.put("topics",learning.topics(skill));
            step.put("status",gap==0 ? "mastered" : current>0 ? "learning" : remaining==0 ? "next" : "later");
            step.put("gap",gap);
            total+=required;
            earned+=required-gap;
            if (gap>0) {
                if (remaining<3) nextGain+=gap;
                remaining++;
                minutes+=materials.stream().mapToInt(m->(Integer)m.get("minutes")).sum();
            }
        }
        for (var step:steps) step.put("gainPercent",percent((Integer)step.get("gap"),total));
        return Map.of("roleId",role,"role",profile.get("targetRoleName"),"steps",steps,
            "readiness",percent(earned,total),"remainingSteps",remaining,"mastered",steps.size()-remaining,
            "afterThreeSteps",percent(earned+nextGain,total),"materialMinutes",minutes,
            "estimatedWeeks",(int)Math.ceil(minutes/240.0),"weeklyHours",4);
    }

    public Map<String,Object> card(String email,org.career.navigator.model.Skill skill) throws SQLException {
        int id=Math.toIntExact(skill.getId());
        var profile=accounts.profile(email);
        var card=new LinkedHashMap<String,Object>();
        card.put("skill",skill);
        card.put("progress",null);
        if (profile!=null && profile.get("targetRoleId") instanceof Integer role) {
            var steps=learning.steps(email,role);
            int total=steps.stream().mapToInt(row -> (Integer)row.get("requiredLevel")).sum();
            for (var row:steps) {
                if (row.get("skillId").equals(id)) {
                    card.put("progress",row);
                    int gap=Math.max(0,(int)row.get("requiredLevel")-(int)row.get("currentLevel"));
                    card.put("gainPercent",percent(gap,total));
                    break;
                }
            }
        }
        card.put("categories",learning.categories(id));
        card.put("topics",learning.topics(id));
        card.put("materials",learning.materials(id,"",null));
        return card;
    }

    public Map<String,Object> dashboard(String email) throws SQLException {
        var summary=new LinkedHashMap<>(plan(email));
        summary.put("profile",accounts.profile(email));
        summary.put("market",learning.market().stream().filter(row->row.get("id").equals(summary.get("roleId")))
            .findFirst().orElse(null));
        return summary;
    }

    public List<String> nextSkills(String email) throws SQLException {
        var profile=accounts.profile(email);
        if (profile==null || !(profile.get("targetRoleId") instanceof Integer role))
            throw new IllegalArgumentException("Select a target role in your profile");
        return learning.steps(email,role).stream()
            .filter(row -> (int)row.get("requiredLevel")>(int)row.get("currentLevel"))
            .limit(3).map(row->(String)row.get("name")).toList();
    }

    private static double percent(int value,int total) {
        return total==0 ? 0 : Math.round(1000.0*value/total)/10.0;
    }

    public List<Map<String,Object>> compare(String email) throws SQLException {
        var rows=learning.market();
        for (var row:rows) {
            int role=(Integer)row.get("id");
            int earned=0,total=0;
            for (var step:learning.steps(email,role)) {
                int required=(Integer)step.get("requiredLevel");
                earned+=Math.min(required,(Integer)step.get("currentLevel"));
                total+=required;
            }
            row.put("readiness",percent(earned,total));
            row.put("topSkills",learning.trends(role));
        }
        return rows;
    }
}
