package org.iquantum.utils;

import org.iquantum.tasks.QTask;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class QTaskImporterTest {

    private static final String HEADER =
            "index,n_qubits,qc_depth,single_qubit_gates,multi_qubit_gates,qubit_topology,n_shots,mapped_backend,application\n";

    @TempDir
    Path dir;

    private Path write(String body) throws IOException {
        return Files.writeString(dir.resolve("tasks.csv"), HEADER + body);
    }

    @Test
    void importsOneQTaskPerRow() throws IOException {
        Path csv = write("""
                0,3,120,"{'rz': 80, 'sx': 30, 'x': 10}",{'cx': 25},"(0, 1); (1, 0); (1, 2); (2, 1)",2000,ibm_hanoi,qft
                1,2,40,"{'x': 5}",{'cx': 3},"(0, 1); (1, 0)",1500,ibm_cairo,ghz
                """);

        List<QTask> tasks = new QTaskImporter().importQTasksFromCsv(csv.toString());

        assertEquals(2, tasks.size());
        QTask first = tasks.get(0);
        assertEquals(0, first.getQTaskId());
        assertEquals(3, first.getNumQubits());
        assertEquals(120, first.getNumLayers());
        assertEquals(2000, first.getNumShots());
        assertEquals("ibm_hanoi", first.getPreferredBackend());
        assertEquals("qft", first.getApplicationName());
    }

    @Test
    void collectsGatesFromSingleAndMultiQubitColumns() throws IOException {
        Path csv = write("0,2,10,\"{'rz': 1, 'sx': 2}\",{'cx': 3},\"(0, 1); (1, 0)\",100,,\n");

        QTask task = new QTaskImporter().importQTasksFromCsv(csv.toString()).get(0);

        assertEquals(List.of("rz", "sx", "cx"), task.getGateSet());
    }

    @Test
    void buildsTheQubitTopologyFromTheEdgeList() throws IOException {
        Path csv = write("0,3,10,\"{'x': 1}\",{'cx': 3},\"(0, 1); (1, 0); (1, 2); (2, 1)\",100,,\n");

        QTask task = new QTaskImporter().importQTasksFromCsv(csv.toString()).get(0);

        assertEquals(3, task.getQubitTopology().getNumQubits());
        assertEquals(2, task.getQubitTopology().getQubits().get(1).getNeighbors().size());
    }

    @Test
    void missingFileIsAnIoError() {
        assertThrows(IOException.class,
                () -> new QTaskImporter().importQTasksFromCsv(dir.resolve("nope.csv").toString()));
    }

    @Test
    void bundledDatasetCanBeImported() throws IOException {
        Path csv = DatasetPaths.resolve("MQT-Set01-298-10-27-IBMQ27-Opt3-Extra.csv");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.exists(csv),
                "dataset not found; run from the repository root or set -D" + DatasetPaths.DATASET_DIR_PROPERTY);

        List<QTask> tasks = new QTaskImporter().importQTasksFromCsv(csv.toString());

        assertEquals(298, tasks.size());
    }
}
