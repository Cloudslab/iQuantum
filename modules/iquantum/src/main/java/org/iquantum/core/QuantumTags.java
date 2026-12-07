package org.iquantum.core;

import org.cloudbus.cloudsim.core.CloudSimTags;

/**
 * Event tags used by the quantum entities (quantum datacenters, quantum brokers and gateways).
 * They are defined as an enum implementing {@link CloudSimTags}, like the tags of the other
 * CloudSim extensions, so they can never collide with the tags of the core engine.
 *
 * @author Hoa Nguyen (original iQuantum tags)
 * @since iQuantum Toolkit 1.0
 */
public enum QuantumTags implements CloudSimTags {
    /** Broker tells a quantum datacenter that it is ready to submit QTasks. */
    QTASK_SUBMIT_READY,
    /** Submits a QTask to a quantum datacenter. */
    QTASK_SUBMIT,
    /** A QTask is returned to the broker once it is finished or failed. */
    QTASK_RETURN,
    /** A quantum datacenter updates the processing of its QTasks. */
    UPDATE_QTASK_PROCESSING,
    /** Cancels a QTask. */
    QTASK_CANCEL,
    /** A QTask failed because the QNode does not have enough qubits. */
    QTASK_FAILED_QUBIT,
    /** A QTask failed because the QNode does not support its gates. */
    QTASK_FAILED_GATES,
    /** A QTask failed because its qubit topology cannot be mapped onto the QNode. */
    QTASK_FAILED_QUBIT_MAP,
    /** Asks for / returns the characteristics of a quantum datacenter. */
    QRESOURCE_CHARACTERISTICS,
    /** Asks all quantum datacenters for their characteristics. */
    QRESOURCE_CHARACTERISTICS_REQUEST,
    /** A quantum datacenter registers itself in the {@link QuantumInformationService}. */
    QREGISTER_RESOURCE,
    /** Asks the {@link QuantumInformationService} for the list of quantum datacenters. */
    QRESOURCE_LIST,
    /** A gateway dispatches the tasks it received to its brokers. */
    CLOUD_GATEWAY_DISPATCH_TASK,
    /** An edge broker offloads a QTask it could not run to the cloud. */
    OFFLOAD_QTASK_FROM_EDGE,
    /** A QNode of the receiving quantum datacenter fails (data: the QNode id). */
    QNODE_FAILURE,
    /** A failed QNode of the receiving quantum datacenter is repaired (data: the QNode id). */
    QNODE_REPAIR,
}
