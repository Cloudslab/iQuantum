/*
 * Title:        iQuantum Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      GPL - http://www.gnu.org/copyleft/gpl.html
 *
 * Copyright (c) 2023, CLOUDS Lab, The University of Melbourne, Australia
 */
package org.iquantum.datacenters;

import org.iquantum.lists.QNodeList;
import org.iquantum.tasks.QTask;
import org.iquantum.backends.quantum.QNode;
import org.cloudbus.cloudsim.Log;
import org.cloudbus.cloudsim.core.CloudSim;
import org.cloudbus.cloudsim.core.SimEntity;
import org.cloudbus.cloudsim.core.CloudSimTags;
import org.cloudbus.cloudsim.core.SimEvent;
import org.cloudbus.cloudsim.core.CloudActionTags;
import org.iquantum.core.QuantumSim;
import org.iquantum.core.QuantumTags;
import org.iquantum.policies.qtasks.QTaskScheduler;

import java.util.List;

public class QDatacenter extends SimEntity {

    /** The characteristics. */
    private QDatacenterCharacteristics characteristics;

    /** The last time qtasks was processed in the Quantum Datacenter. */
    private double lastProcessTime;

    private String regionalCISName;


    public QDatacenter(String name, QDatacenterCharacteristics characteristics) {
        super(name);
        setLastProcessTime(0.0);
        setCharacteristics(characteristics);

        for (QNode qNode : getCharacteristics().getQNodeList()) {
            qNode.setQDatacenter(this);
        }

        /** Store id of the Quantum Datacenter in the characteristics. */
        getCharacteristics().setId(super.getId());


    }

    protected void setCharacteristics(QDatacenterCharacteristics characteristics) {
        this.characteristics = characteristics;
    }

    public QDatacenterCharacteristics getCharacteristics() {
        return characteristics;
    }


    public void setLastProcessTime(double lastProcessTime) {
        this.lastProcessTime = lastProcessTime;
    }

    public double getLastProcessTime() {
        return lastProcessTime;
    }

    public void setRegionalCISName(String regionalCISName) {
        this.regionalCISName = regionalCISName;
    }

    public String getRegionalCISName() {
        return regionalCISName;
    }


    @Override
    public void startEntity() {
        Log.printlnConcat(getName(), " is starting...");
        // This resource should register to regional CIS
        // If it is not specified, then it will be registered to the default CIS entity
        int cisId = CloudSim.getEntityId(regionalCISName);
        if (cisId == -1) {
            cisId = QuantumSim.getQuantumInformationServiceEntityId();
        }

        // Send the registration request to the CIS to register the QDatacenter
        sendNow(cisId, QuantumTags.QREGISTER_RESOURCE, getId());
        registerOtherEntity();
    }

    private void registerOtherEntity() {
    }

    @Override
    public void processEvent(SimEvent ev) {
        int srcId = -1;

        switch (ev.getTag()) {
            case QuantumTags.QRESOURCE_CHARACTERISTICS:
                srcId = ((Integer) ev.getData()).intValue();
                sendNow(srcId, ev.getTag(), getCharacteristics());
                break;

            case QuantumTags.QTASK_SUBMIT_READY:
                int[] data = new int[2];
                data[0] = getId();
                srcId = ((Integer) ev.getData()).intValue();
                send(srcId, CloudSim.getMinTimeBetweenEvents(), ev.getTag(), data);
                break;

            case QuantumTags.QTASK_SUBMIT:
                processQTaskSubmit(ev,false);
                break;

            case QuantumTags.UPDATE_QTASK_PROCESSING:
                updateQTaskProcessing();
                checkQTaskCompletion();
                break;

            case QuantumTags.QTASK_FAILED_QUBIT:
                try {
                    processQTask(ev, QuantumTags.QTASK_FAILED_QUBIT);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
                break;

            case QuantumTags.QTASK_FAILED_GATES:
                try {
                    processQTask(ev, QuantumTags.QTASK_FAILED_GATES);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
                break;
            case QuantumTags.QTASK_FAILED_QUBIT_MAP:
                try {
                    processQTask(ev, QuantumTags.QTASK_FAILED_QUBIT_MAP);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
                break;

            case QuantumTags.QNODE_FAILURE:
                processQNodeFailure(((Integer) ev.getData()).intValue());
                break;

            case QuantumTags.QNODE_REPAIR:
                processQNodeRepair(((Integer) ev.getData()).intValue());
                break;

            // other unknown tags are processed by this method
            default:
                processOtherEvent(ev);
                break;
        }

    }

    /**
     * Takes a QNode down: the work done so far is accounted, then every QTask it was running or queuing is
     * returned to its broker with the status {@link QTask#FAILED_RESOURCE_UNAVAILABLE}.
     *
     * @param qNodeId the id of the failing QNode
     */
    protected void processQNodeFailure(int qNodeId) {
        QNode qNode = QNodeList.getById(getCharacteristics().getQNodeList(), qNodeId);
        if (qNode == null || !qNode.isOperational()) {
            return;
        }
        setLastProcessTime(Double.NEGATIVE_INFINITY);   // force the progress update below
        updateQTaskProcessing();
        checkQTaskCompletion();                          // tasks that finished just before the failure count
        qNode.setOperational(false);
        Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": QNode #", qNodeId, " failed");
        for (QTask qTask : qNode.getQTaskScheduler().failAllQTasks()) {
            sendNow(qTask.getBrokerId(), QuantumTags.QTASK_RETURN, qTask);
        }
    }

    /**
     * Brings a failed QNode back into service.
     *
     * @param qNodeId the id of the repaired QNode
     */
    protected void processQNodeRepair(int qNodeId) {
        QNode qNode = QNodeList.getById(getCharacteristics().getQNodeList(), qNodeId);
        if (qNode == null || qNode.isOperational()) {
            return;
        }
        qNode.setOperational(true);
        Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": QNode #", qNodeId, " repaired");
    }

    private void processQTask(SimEvent ev, CloudSimTags type) throws Exception {
        QTask QTask = (QTask) ev.getData();
        switch (type) {
            case QuantumTags.QTASK_FAILED_QUBIT:
                QTask.setQTaskStatus(QTask.FAILED_QUBITS_INSUFFICIENT);
                sendNow(QTask.getBrokerId(), QuantumTags.QTASK_RETURN, QTask);
                break;

            case QuantumTags.QTASK_FAILED_GATES:
                QTask.setQTaskStatus(QTask.FAILED_GATES_INSUFFICIENT);
                sendNow(QTask.getBrokerId(), QuantumTags.QTASK_RETURN, QTask);
                break;

            case QuantumTags.QTASK_FAILED_QUBIT_MAP:
                QTask.setQTaskStatus(QTask.FAILED_QUBIT_MAP);
                sendNow(QTask.getBrokerId(), QuantumTags.QTASK_RETURN, QTask);
                break;

            default:
                break;
        }
    }

    private void checkQTaskCompletion() {
        List<? extends QNode> qNodeList = getCharacteristics().getQNodeList();
        for (QNode qNode : qNodeList) {
            QTaskScheduler scheduler = qNode.getQTaskScheduler();
            while (scheduler.isFinishedQTasks()) {
                QTask QTask = scheduler.getNextFinishedQTask();
                if (QTask != null) {
                    sendNow(QTask.getBrokerId(), QuantumTags.QTASK_RETURN, QTask);
                }
            }
        }
    }

    private void processOtherEvent(SimEvent ev) {
        if (ev == null) {
            Log.printlnConcat(getName(), ".processOtherEvent(): Error - an event is null.");
        }
    }

    protected void processQTaskSubmit(SimEvent ev, boolean ack) {
        updateQTaskProcessing();
        try {
            QTask QTask = (QTask) ev.getData();
            int qBrokerId = QTask.getBrokerId();

            // checks whether this qtask has finished or not
            if (QTask.isFinished()) {
                String name = CloudSim.getEntityName(QTask.getBrokerId());
                Log.printlnConcat(getName(), ": Warning - QTask #", QTask.getQTaskId(), " owned by ", name,
                        " is already completed/finished.");
                Log.println("Therefore, it is not being executed again");
                Log.println();

                // NOTE: If a QTask has finished, then it won't be processed.
                // So, if ack is required, this method sends back a result.
                // If ack is not required, this method don't send back a result.
                // Hence, this might cause iQuantum to be hanged since waiting
                // for this QTask back.
                sendNow(qBrokerId, QuantumTags.QTASK_RETURN, QTask);
                return;
            }

            QTask.setResourceParameter(getId(),getCharacteristics().getCostPerSecond());

            // Process the QTask
            int qNodeId = QTask.getQNodeId();


            // Get the QNode
            QNode qNode = QNodeList.getById(getCharacteristics().getQNodeList(), qNodeId);
            if (qNode != null && !qNode.isOperational()) {
                // the QNode is down: hand the QTask straight back so that its broker can place it elsewhere
                QTask.setQTaskStatus(QTask.FAILED_RESOURCE_UNAVAILABLE);
                QTask.setAttribute("progress", 0.0);
                sendNow(qBrokerId, QuantumTags.QTASK_RETURN, QTask);
                return;
            }
            // Temporary ignore the transfer time (will be considered in the future)
            double transferTime = 0.0;

            QTaskScheduler scheduler = qNode.getQTaskScheduler();
            double estimatedCompletionTime = scheduler.qtaskSubmit(QTask, transferTime);

            if(estimatedCompletionTime > 0.0 && !Double.isInfinite(estimatedCompletionTime)) {
                estimatedCompletionTime += transferTime;
                send(getId(), estimatedCompletionTime, QuantumTags.UPDATE_QTASK_PROCESSING);
            }

        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        checkQTaskCompletion();

    }

    private void updateQTaskProcessing() {
        // if some time passed since last processing
        // R: for term is to allow loop at simulation start. Otherwise, one initial
        // simulation step is skipped and schedulers are not properly initialized
        if (CloudSim.clock() < 0.111 || CloudSim.clock() >= getLastProcessTime() + CloudSim.getMinTimeBetweenEvents()) {
            List<? extends QNode> list = getCharacteristics().getQNodeList();
            double smallerTime = Double.MAX_VALUE;
            // for each host...
            for (int i = 0; i < list.size(); i++) {
                QNode qNode = list.get(i);
                double time = qNode.updateQTaskProcessing(CloudSim.clock());
                // what time do we expect that the next qtask will finish?
                if (time < smallerTime) {
                    smallerTime = time;
                }
            }
            if (smallerTime != Double.MAX_VALUE) {
                schedule(getId(), (smallerTime - CloudSim.clock()), QuantumTags.UPDATE_QTASK_PROCESSING);
            }
            setLastProcessTime(CloudSim.clock());
        }
    }

    @Override
    public void shutdownEntity() {

    }

}

