package org.career.navigator.service;

import org.career.navigator.dto.SkillGraph;
import org.career.navigator.repository.LearningRepository;
import org.career.navigator.repository.SkillCatalog;
import java.sql.SQLException;

public class SkillGraphService {
    private final SkillCatalog catalog;
    private final LearningRepository learning;

    public SkillGraphService(SkillCatalog catalog,LearningRepository learning) {
        this.catalog=catalog;
        this.learning=learning;
    }

    public SkillGraph graph() throws SQLException {
        var nodes=catalog.all().stream()
            .map(s->new SkillGraph.Node(s.getId(),s.getName(),s.getDescription())).toList();
        var edges=learning.graphEdges().stream().map(row->new SkillGraph.Edge(
            ((Number)row.get("from")).longValue(),((Number)row.get("to")).longValue())).toList();
        return new SkillGraph(nodes,edges);
    }
}
