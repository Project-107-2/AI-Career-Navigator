package org.career.navigator;

import com.sun.net.httpserver.HttpServer;
import org.career.navigator.dto.*;
import org.career.navigator.integration.TrudvsemClient;
import org.career.navigator.model.*;
import org.career.navigator.repository.*;
import org.career.navigator.service.*;
import org.junit.jupiter.api.Test;
import java.net.*;
import java.util.*;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;

class MarketIntegrationTest {
    @Test void importsVacanciesAndTracksSalaryHistory() throws Exception {
        var skills=SkillCatalog.fromDatabase();
        var roles=RoleRepository.fromDatabase(skills);
        var role=new Role(901L,"Integration role","Analytics","Analytics","Junior",List.of("analyst"));
        role.setSkills(List.of(new RoleSkill(skills.requireById(3L),3)));
        roles.add(role);
        assertEquals(901L,roles.findByName(role.getName()).getId());
        assertTrue(roles.findByCategory("Analytics").stream().anyMatch(r->r.getId()==901L));
        var stored=roles.findById(901L);
        assertEquals("analyst",stored.getSearchQueries().getFirst());
        assertEquals(3,stored.getSkills().getFirst().getRequiredLevel());
        var http=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        http.createContext("/vacancies",exchange->{
            var json="""
                {"results":{"vacancies":[{"vacancy":{"id":"a","job-name":"SQL analyst","salary_min":100,"salary_max":200,
                    "vac_url":"https://trudvsem.ru/vacancy/card/123/a"}},
                    {"vacancy":{"id":"b","job-name":"SQL","salary_min":50}},
                    {"vacancy":{"id":"c","job-name":"unrelated","salary_max":1000}}]}}
                """.getBytes();
            exchange.sendResponseHeaders(200,json.length); exchange.getResponseBody().write(json); exchange.close();
        });
        http.start();
        try {
            var client=new TrudvsemClient(skills,"http://127.0.0.1:"+http.getAddress().getPort());
            var vacancies=client.searchAll(List.of("analytics","","analyst"),50);
            assertEquals(3,vacancies.size());
            var stats=new StatsService().compute(role,vacancies);
            assertEquals(2,stats.vacancyCount()); assertEquals(100,stats.salaryMedian());
            var db=new PostgresVacancyRepository();
            db.saveVacancies(role.getId(),null,vacancies);
            int count=db.countTotalVacancies();
            db.saveVacancies(role.getId(),"trudvsem",vacancies);
            assertEquals(count,db.countTotalVacancies());
            var listings=db.latestByRole(role.getId());
            assertEquals(2,listings.size());
            assertEquals("https://trudvsem.ru/vacancy/card/123/a",listings.get(1).get("url"));
            db.saveSnapshot(role.getId(),LocalDate.now().minusYears(1),new RoleStats(901L,1,80,"RUR",List.of()));
            db.saveSnapshot(role.getId(),LocalDate.now(),stats);
            assertEquals(stats,db.findLatestSnapshot(901L).orElseThrow());
            assertEquals(2,db.findDailySnapshots(901L).size());
            assertTrue(db.countCachedRoles()>0);
            var market=new LearningRepository();
            var row=market.market().stream().filter(r->r.get("id").equals(901)).findFirst().orElseThrow();
            assertEquals(25.0,((Number)row.get("salaryGrowth")).doubleValue());
            assertEquals(100.0,((Number)row.get("vacancyGrowth")).doubleValue());
            assertEquals("SQL",market.trends(901).getFirst().get("name"));
        } finally {
            http.stop(0);
            try(var db=Database.connect(); var stmt=db.prepareStatement("DELETE FROM roles WHERE id=901")) {
                stmt.executeUpdate();
            }
        }
    }

    @Test void userAdaptersRoundTripProfile() {
        for(var users:List.of(new InMemoryUserRepository(),new PostgresUserRepository(
                System.getenv("DB_URL"),"test","test"))) {
            var u=new User("User","legacy.user@example.ru","hash");
            assertNull(users.findByEmail(u.email));
            u.grade="Junior"; u.targetRole="Java Developer";
            users.save(u);
            assertEquals(u.targetRole,users.findByEmail(u.email).targetRole);
            u.name="Renamed"; users.save(u);
            assertEquals("Renamed",users.findByEmail(u.email).name);
        }
    }
}
