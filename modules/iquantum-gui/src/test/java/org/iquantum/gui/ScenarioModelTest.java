/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.gui;

import org.iquantum.report.Scenario;
import org.iquantum.report.ScenarioLoader;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioModelTest {

    @Test
    void everyShippedScenarioSurvivesTheBuilder() throws Exception {
        List<Path> files;
        try (Stream<Path> s = Files.list(Path.of("../../scenarios"))) {
            files = s.filter(p -> p.toString().endsWith(".yaml")).sorted().toList();
        }
        assertFalse(files.isEmpty());
        for (Path f : files) {
            String text = Files.readString(f);
            Scenario original = ScenarioLoader.parse(text);
            String rebuilt = ScenarioModel.fromYaml(text).toYaml();
            Scenario again = ScenarioLoader.parse(rebuilt);
            assertEquals(original, again, f + " changed in the builder:\n" + rebuilt);
        }
    }

    @Test
    void aNewScenarioBuiltInTheTablesIsValid() {
        ScenarioModel m = new ScenarioModel();
        m.name = "built";
        m.workflow = "pipeline";
        m.rows(ScenarioModel.DATACENTERS).add(ScenarioModel.newRow(ScenarioModel.DATACENTERS));
        m.rows(ScenarioModel.VMS).add(ScenarioModel.newRow(ScenarioModel.VMS));
        m.rows(ScenarioModel.CLOUDLETS).add(ScenarioModel.newRow(ScenarioModel.CLOUDLETS));
        Map<String, String> generic = ScenarioModel.newRow(ScenarioModel.QNODES);
        generic.putAll(Map.of("name", "Big", "kind", "generic", "device", "", "qubits", "127", "quantum_volume", "128",
                "clops", "5000"));
        m.rows(ScenarioModel.QNODES).add(ScenarioModel.newRow(ScenarioModel.QNODES));
        m.rows(ScenarioModel.QNODES).add(generic);
        m.rows(ScenarioModel.QTASKS).add(ScenarioModel.newRow(ScenarioModel.QTASKS));
        Map<String, String> experiment = ScenarioModel.newRow(ScenarioModel.EXPERIMENTS);
        experiment.put("type", "qec");
        experiment.put("parameters", "code=repetition, distances=[3, 5], p=[0.05, 0.1], shots=1000");
        m.rows(ScenarioModel.EXPERIMENTS).add(experiment);
        m.faults = true;
        Map<String, String> outage = ScenarioModel.newRow(ScenarioModel.OUTAGES);
        outage.put("node", "Big");
        m.rows(ScenarioModel.OUTAGES).add(outage);
        Scenario s = ScenarioLoader.parse(m.toYaml());
        assertEquals(2, s.quantum().datacenters().get(0).nodes().size());
        assertTrue(s.quantum().faultTolerant());
        assertEquals(List.of(3.0, 5.0), s.experiments().get(0).list("distances"));
        assertEquals(Scenario.Workflow.PIPELINE, s.workflow());
    }
}
