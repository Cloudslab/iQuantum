package org.iquantum.brokers;

import org.iquantum.backends.quantum.QNode;
import org.cloudbus.cloudsim.core.SimEvent;
import org.cloudbus.cloudsim.core.CloudSim;
import org.cloudbus.cloudsim.core.CloudActionTags;
import org.iquantum.core.QuantumSim;
import org.iquantum.core.QuantumTags;
import org.iquantum.datacenters.QDatacenterCharacteristics;
import org.iquantum.datacenters.QEdgeDatacenter;
import org.iquantum.gateways.CloudGateway;
import org.iquantum.gateways.EdgeGateway;
import org.iquantum.lists.QNodeList;
import org.iquantum.policies.qtasks.QNodeSelectionLottery;
import org.iquantum.tasks.QTask;
import org.cloudbus.cloudsim.Log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Quantum Edge Broker
 */
public class QEdgeBroker extends QBroker{

    protected EdgeGateway edgeGateway;

    protected CloudGateway cloudGateway;


    public QEdgeBroker(String name) throws Exception {
        super(name);
    }

    @Override
    protected void processQTaskOffload(SimEvent ev) {

    }

    @Override
    protected void processQResourceCharacteristicsRequest(SimEvent ev) {
        List<Integer> qdatacenterIdsList = QuantumSim.getQuantumResourceList();
        List<Integer> qcloudDatacenterIdsList = new ArrayList<>();
        assert qdatacenterIdsList != null;
        for (Integer qdatacenterId : qdatacenterIdsList) {
            if (CloudSim.getEntity(qdatacenterId) instanceof QEdgeDatacenter) {
                qcloudDatacenterIdsList.add(qdatacenterId);
            }
        }
        setDatacenterIdsList(qcloudDatacenterIdsList);
        setDatacenterCharacteristicsList(new HashMap<Integer, QDatacenterCharacteristics>());

        Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": Quantum Edge Resource List received with ",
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
        QNodeSelectionLottery qnodeselection = new QNodeSelectionLottery(0.5, 0.5);
        QNode qNode = null;
        for (QTask qTask : getQTaskList()) {
            if (qTask.getQNodeId() == -1) {
                // APPLY SIMPLE LOTTERY BACKEND SELECTION STRATEGY
                List<? extends QNode> preQNodes;
                preQNodes = preScheduleQTask((List<QNode>) qNodeList, qTask);
                if(!preQNodes.isEmpty()) {
                    qNode = qnodeselection.selectQNode(preQNodes);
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
                } else {
                    if(!Log.isDisabled()) {
                        Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": Try offloading QTask to Cloud ", qTask.getQTaskId(),
                                ": No sufficient QNode at Edge layer is available.");
                    }
                    qTask.setBrokerId(-1);
                    failedQTasks.add(qTask);
                    numQTaskFailed++;
                }
            } else
            {
                if(!Log.isDisabled()) {
                    Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": Postponing execution of QTask ", qTask.getQTaskId(),
                            ": No sufficient QNode available.");
                    Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": Try offloading QTask to Cloud ", qTask.getQTaskId(),
                            ": No sufficient QNode at Edge layer is available.");
                }
                qTask.setBrokerId(-1);
                failedQTasks.add(qTask);
                numQTaskFailed++;
            }
        }
        // If this task is submitted to Edge Layer, it can be offloaded to Cloud Layer
        sendNow(getCloudGateway().getId(),QuantumTags.OFFLOAD_QTASK_FROM_EDGE, failedQTasks);
        getQTaskList().removeAll(new java.util.HashSet<>(submittedQTasks));   // QTasks compare by identity; a set keeps this linear
        getQTaskList().removeAll(new java.util.HashSet<>(failedQTasks));   // QTasks compare by identity; a set keeps this linear
    }

    public void setEdgeGateway(EdgeGateway edgeGateway) {
        this.edgeGateway = edgeGateway;
    }

    public void setCloudGateway(CloudGateway cloudGateway) {
        this.cloudGateway = cloudGateway;
    }

    public EdgeGateway getEdgeGateway() {
        return edgeGateway;
    }

    public CloudGateway getCloudGateway() {
        return cloudGateway;
    }

}
