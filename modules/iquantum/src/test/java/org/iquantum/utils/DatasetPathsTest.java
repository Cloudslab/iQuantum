package org.iquantum.utils;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DatasetPathsTest {

    private final String original = System.getProperty(DatasetPaths.DATASET_DIR_PROPERTY);

    @AfterEach
    void restoreProperty() {
        if (original == null) {
            System.clearProperty(DatasetPaths.DATASET_DIR_PROPERTY);
        } else {
            System.setProperty(DatasetPaths.DATASET_DIR_PROPERTY, original);
        }
    }

    @Test
    void defaultsToDatasetIquantumUnderTheWorkingDirectory() {
        System.clearProperty(DatasetPaths.DATASET_DIR_PROPERTY);

        Path expected = Paths.get(System.getProperty("user.dir"), "dataset", "iquantum");
        assertEquals(expected, DatasetPaths.datasetDir());
        assertEquals(expected.resolve("a.csv"), DatasetPaths.resolve("a.csv"));
    }

    @Test
    void systemPropertyOverridesTheDirectory() {
        System.setProperty(DatasetPaths.DATASET_DIR_PROPERTY, "/data/iq");

        assertEquals(Paths.get("/data/iq"), DatasetPaths.datasetDir());
        assertEquals(Paths.get("/data/iq", "IBMQTopologies"), DatasetPaths.resolve("IBMQTopologies"));
    }
}
