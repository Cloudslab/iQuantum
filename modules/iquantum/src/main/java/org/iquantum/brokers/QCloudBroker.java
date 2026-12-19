package org.iquantum.brokers;

import org.iquantum.backends.quantum.QNode;
import org.cloudbus.cloudsim.core.SimEvent;
import org.cloudbus.cloudsim.core.CloudSim;
import org.cloudbus.cloudsim.core.CloudActionTags;
import org.iquantum.core.QuantumSim;
import org.iquantum.core.QuantumTags;
import org.iquantum.datacenters.CEdgeDatacenter;
import org.iquantum.datacenters.QCloudDatacenter;
import org.iquantum.datacenters.QDatacenterCharacteristics;
import org.iquantum.lists.QNodeList;
import org.iquantum.policies.qtasks.QNodeSelectionLottery;
import org.iquantum.tasks.QTask;
import org.cloudbus.cloudsim.Log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Quantum Cloud Broker
 */
public class QCloudBroker extends QBroker{
    public QCloudBroker(String name) throws Exception {
        super(name);
    }

    /** Seed of the lottery placement, or null for unseeded placement (the iQuantum default). */
    private Long placementSeed;

    /** Placement batches drawn so far, so each batch has its own seeded stream. */
    private int placementBatches;

    /**
     * Makes lottery placement reproducible: every submission batch draws from a stream seeded with this seed and the
     * batch number. Without it placement is unseeded, as in iQuantum.
     *
     * @param seed the seed
     */
    public void setPlacementSeed(long seed) {
        this.placementSeed = seed;
    }

    private QNodeSelectionLottery newLottery() {
        return placementSeed == null ? new QNodeSelectionLottery(0.5, 0.5)
                : new QNodeSelectionLottery(0.5, 0.5, placementSeed * 1_000_003L + placementBatches++);
    }

    @Override
    protected void processQResourceCharacteristicsRequest(SimEvent ev) {
        List<Integer> qdatacenterIdsList = QuantumSim.getQuantumResourceList();
        List<Integer> qcloudDatacenterIdsList = new ArrayList<>();
        assert qdatacenterIdsList != null;
        for (Integer qdatacenterId : qdatacenterIdsList) {
            if (CloudSim.getEntity(qdatacenterId) instanceof QCloudDatacenter) {
                qcloudDatacenterIdsList.add(qdatacenterId);
            }
        }
        setDatacenterIdsList(qcloudDatacenterIdsList);
        setDatacenterCharacteristicsList(new HashMap<Integer, QDatacenterCharacteristics>());

        Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": Quantum Cloud Resource List received with ",
                getDatacenterIdsList().size(), " resource(s)");

        for (Integer datacenterId : getDatacenterIdsList()) {
            sendNow(datacenterId, QuantumTags.QRESOURCE_CHARACTERISTICS, getId());
        }
    }

    @Override
    protected void processQTaskSubmit(SimEvent ev) {
        int[] data = (int[]) ev.getData();
        int qDatacenter = data[0];
        List<QTask> submittedQTasks = new ArrayList<QTask>();
        List<QTask> failedQTasks = new ArrayList<QTask>();
        Log.printlnConcat(CloudSim.clock(), ": ", getName(), " : Started scheduling all QTasks to QDatacenter #", qDatacenter);

        List<? extends QNode> qNodeList = getQDatacenterCharacteristicsList().get(qDatacenter).getQNodeList();
        setQNodeList(qNodeList);
        QNodeSelectionLottery qnodeselection = newLottery();
        QNode qNode = null;
        for (QTask qTask : getQTaskList()) {
            if (qTask.getQNodeId() == -1) {
                // APPLY SIMPLE LOTTERY BACKEND SELECTION STRATEGY
                List<? extends QNode> preQNodes;
                preQNodes = preScheduleQTask((List<QNode>) qNodeList, qTask);
                if(preQNodes.size() > 1) {
                    qNode = qnodeselection.selectQNode(preQNodes);
                    qTask.setQNodeId(qNode.getId());
                }
                else if(preQNodes.size() == 1) {
                    qNode = preQNodes.get(0);
                    qTask.setQNodeId(qNode.getId());
                }
            } else {
                // Submit qtask to a specific QNode
                qNode = QNodeList.getById(getQNodeList(), qTask.getQNodeId());
                if (qNode == null) {
                    if(!Log.isDisabled()) {
                        Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": Postponing execution of QTask ", qTask.getQTaskId(),
                                ": QNode is not available");
                    }
                    continue;
                }
            }
            /** QNode must have enough resources to execute the QTask
             * number of qubits of QNode >= number of qubits of QTask
             */
            if (qNode!=null) {
                if (!Log.isDisabled()) {
                    Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": Checking if QNode #", qNode.getId(), " has enough qubits/gates to execute QTask",
                            qTask.getQTaskId());
                }
                if(verifyConstraints(qNode, qTask, submittedQTasks)) {
                    if (!Log.isDisabled()) {
                        Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": Sending QTask ",
                                qTask.getQTaskId(), " to QNode #", qNode.getId());
                    }
                    sendNow(qNode.getQDatacenter().getId(), QuantumTags.QTASK_SUBMIT, qTask);
                    numQTaskSubmitted++;
                    submittedQTasks.add(qTask);
                }
            } else
            {
                if(!Log.isDisabled()) {
                    Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": Postponing execution of QTask ", qTask.getQTaskId(),
                            ": No sufficient QNode available.");
                }
                failedQTasks.add(qTask);
                numQTaskFailed++;
                // If this task is submitted to Edge Layer, it can be offloaded to Cloud Layer
            }
        }
        getQTaskList().removeAll(new java.util.HashSet<>(submittedQTasks));   // QTasks compare by identity; a set keeps this linear
        getQTaskList().removeAll(new java.util.HashSet<>(failedQTasks));   // QTasks compare by identity; a set keeps this linear
    }

    protected void processQTaskOffload(SimEvent ev) {
        setQTaskList((List<QTask>) ev.getData());
        for (QTask qtask : getQTaskList()) {
            qtask.setBrokerId(getId());
        }
        for (Integer datacenterId : getDatacenterIdsList()) {
            sendNow(datacenterId, QuantumTags.QTASK_SUBMIT_READY, getId());
        }
    }
    }
