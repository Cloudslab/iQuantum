/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qputwin;

/**
 * An error reported by the QPUTwin API (for example {@code UnknownBackendError} or
 * {@code TopologicalCompilationError}) or a failure to reach it.
 */
public class QPUTwinException extends RuntimeException {

    private final String type;
    private final int httpStatus;

    /**
     * @param type       the QPUTwin error type, or {@code "ConnectionError"} when the API could not be reached
     * @param message    the message
     * @param httpStatus the HTTP status, or 0 without a response
     * @param cause      the underlying exception, or {@code null}
     */
    public QPUTwinException(String type, String message, int httpStatus, Throwable cause) {
        super(type + ": " + message, cause);
        this.type = type;
        this.httpStatus = httpStatus;
    }

    /**
     * A failure to install, start or reach the QPUTwin that comes with iQuantum2.
     *
     * @param message the message
     */
    public QPUTwinException(String message) {
        this(message, null);
    }

    /**
     * @param message the message
     * @param cause   the underlying exception, or {@code null}
     */
    public QPUTwinException(String message, Throwable cause) {
        super(message, cause);
        this.type = "ServiceError";
        this.httpStatus = 0;
    }

    /** @return the QPUTwin error type */
    public String getType() {
        return type;
    }

    /** @return the HTTP status, or 0 without a response */
    public int getHttpStatus() {
        return httpStatus;
    }
}
