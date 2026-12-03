package org.career.navigator;

import java.nio.file.*;
import java.util.*;
import org.career.navigator.integration.LearningAssistant;
import org.career.navigator.repository.*;
import org.career.navigator.model.*;
import org.career.navigator.service.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ConfigurationTest {
    @Test void readLocalConfiguration(@TempDir Path temp) throws Exception {
        Path env=temp.resolve(".env");
        assertTrue(Database.readEnv(env).isEmpty());
        Files.writeString(env,"# example\n\nDB_USER = 'career'\nBAD_LINE\nPORT=5432\nTITLE=\"local test\"\n");
        assertEquals(Map.of("DB_USER","career","PORT","5432","TITLE","local test"),Database.readEnv(env));
        assertThrows(IllegalStateException.class,()->Database.required("CAREER_TEST_MISSING_SETTING"));
    }

    @Test void missingProviderHasExplicitFailure() {
        var assistant=LearningAssistant.configured();
        assertThrows(IllegalStateException.class,()->assistant.questions("SQL","hard"));
        assertThrows(IllegalStateException.class,()->assistant.advice(List.of("SQL")));
    }

    @Test void resolvesCatalogNamesAndUpdatedRequirements() {
        var catalog=new SkillCatalog();
        var roles=new RoleRepository(catalog);
        var role=new Role(98L,"Intern","Starter");
        role.setId(99L); role.setName("Analyst"); role.setDescription("First role");
        role.setCategory("Data"); role.setGrade("Junior"); role.setSearchQueries(List.of("аналитик"));
        var requirement=new RoleSkill(catalog.requireById(1L),1);
        requirement.setSkill(catalog.requireById(3L)); requirement.setRequiredLevel(3);
        role.setSkills(List.of(requirement)); roles.add(role);
        assertEquals("First role",roles.findById(99L).getDescription());
        assertEquals("Junior",roles.findByName(" analyst ").getGrade());
        assertTrue(roles.findByCategory("DATA").contains(role)); assertTrue(roles.findByCategory("").contains(role));
        assertNull(roles.findByName(null)); assertNull(roles.findByName("missing"));
        assertNull(roles.findById(null)); assertFalse(roles.isBackedByDatabase());
        var skill=requirement.getSkill();
        var test=new SkillTestResult(1L,skill,1,1,false,1);
        test.setUserId(2L); test.setCorrectAnswers(3); test.setTotalQuestions(4);
        test.setPassed(true); test.setConfirmedLevel(2); test.setSkill(skill);
        assertEquals(3,test.getCorrectAnswers()); assertEquals(4,test.getTotalQuestions());
        var assessment=new UserSkillAssessment(1L,catalog.requireById(1L),1);
        assessment.setUserId(2L); assessment.setLevel(5); assessment.setSkill(skill);
        var result=new MatchService().calculateMatch(2L,role,List.of(assessment),List.of(test));
        assertEquals(2,result.getMissingSkills().getFirst().getCurrentLevel());
        assertEquals(3,result.getMissingSkills().getFirst().getRequiredLevel());
    }
}
