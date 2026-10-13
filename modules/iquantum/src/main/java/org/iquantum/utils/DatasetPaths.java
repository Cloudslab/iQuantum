package org.iquantum.utils;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Locates the iQuantum datasets (IBM topologies and quantum task sets).
 * <p>
 * By default datasets are looked up in {@code dataset/iquantum} relative to the working
 * directory, which is the repository root when the examples are started with
 * {@code mvn exec:java -pl modules/iquantum-examples}. Set the system property
 * {@value #DATASET_DIR_PROPERTY} to use another directory.
 *
 * @since iQuantum Toolkit 1.0
 */
public final class DatasetPaths {

    /** System property that overrides the dataset directory. */
    public static final String DATASET_DIR_PROPERTY = "iquantum.dataset.dir";

    private DatasetPaths() {
    }

    /**
     * Gets the directory that holds the iQuantum datasets.
     *
     * @return the dataset directory
     */
    public static Path datasetDir() {
        String override = System.getProperty(DATASET_DIR_PROPERTY);
        if (override != null && !override.isBlank()) {
            return Paths.get(override);
        }
        return Paths.get(System.getProperty("user.dir"), "dataset", "iquantum");
    }

    /**
     * Resolves a file or folder inside the dataset directory.
     *
     * @param relative the name of the file or folder, relative to the dataset directory
     * @return the full path
     */
    public static Path resolve(String relative) {
        return datasetDir().resolve(relative);
    }
}
