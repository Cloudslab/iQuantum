package org.iquantum.gateways;

import org.iquantum.brokers.CCloudBroker;
import org.iquantum.brokers.CEdgeBroker;
import org.iquantum.brokers.QCloudBroker;
import org.iquantum.brokers.QEdgeBroker;
import org.cloudbus.cloudsim.core.SimEntity;
import org.cloudbus.cloudsim.core.SimEvent;
import org.cloudbus.cloudsim.core.CloudSim;
import org.cloudbus.cloudsim.core.CloudActionTags;
import org.iquantum.core.QuantumSim;
import org.iquantum.core.QuantumTags;
import org.cloudbus.cloudsim.Cloudlet;
import org.iquantum.tasks.QTask;
import org.cloudbus.cloudsim.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * Edge Gateway
 */
public class EdgeGateway extends Gateway {
    protected String name;
    /** List of all Cloudlet submitted to the cloud gateway. */
    protected List<? extends Cloudlet> cTaskList;

    /** List of all QTask submitted to the cloud gateway. */
    protected List<? extends QTask> qTaskList;

    protected CEdgeBroker cBroker;

    protected QEdgeBroker qBroker;

    /** Linked Cloud Gateway that will be used to offload Tasks. */
    protected CloudGateway cloudGateway;

    public EdgeGateway(String name, CEdgeBroker cBroker, QEdgeBroker qBroker) throws Exception {
        super(name);
        this.cBroker = cBroker;
        this.qBroker = qBroker;
        setCTaskList(new ArrayList<>());
        setQTaskList(new ArrayList<>());
    }
    public EdgeGateway(String name, CEdgeBroker cBroker) throws Exception {
        super(name);
        this.name = name;
        this.cBroker = cBroker;
        this.qBroker = null;
        setCTaskList(new ArrayList<>());
        setQTaskList(new ArrayList<>());
    }

    public EdgeGateway(String name, QEdgeBroker qBroker) throws Exception {
        super(name);
        this.name = name;
        this.cBroker = null;
        this.qBroker = qBroker;
        setCTaskList(new ArrayList<>());
        setQTaskList(new ArrayList<>());
    }

    public EdgeGateway(String name, CEdgeBroker cBroker, QEdgeBroker qBroker, CloudGateway cloudGateway) throws Exception {
        super(name);
        this.cBroker = cBroker;
        this.qBroker = qBroker;
        this.cloudGateway = cloudGateway;
        setCTaskList(new ArrayList<>());
        setQTaskList(new ArrayList<>());
        qBroker.setEdgeGateway(this);
        qBroker.setCloudGateway(cloudGateway);

    }

    // GETTERS AND SETTERS
    protected <T extends Cloudlet> void setCTaskList(List<T> ctaskList) {
        this.cTaskList = ctaskList;
    }

    public <T extends Cloudlet> List<T> getCTaskList() {
        return (List<T>) cTaskList;
    }
    protected <T extends QTask> void setQTaskList(List<T> qtaskList) {
        this.qTaskList = qtaskList;
    }

    public <T extends QTask> List<T> getQTaskList() {
        return (List<T>) qTaskList;
    }

    public void submitTasks(List<? extends Cloudlet> cTaskList, List<? extends QTask> qTaskList) {
        getCTaskList().addAll(cTaskList);
        getQTaskList().addAll(qTaskList);
    }

    public void submitQTasks(List<? extends QTask> qTaskList) {
        getQTaskList().addAll(qTaskList);
    }

    public void submitCTasks(List<? extends Cloudlet> cTaskList) {
        getCTaskList().addAll(cTaskList);
    }


    @Override
    public void startEntity() {
        Log.printlnConcat(getName(), " is starting...");
        schedule(getId(), 0, QuantumTags.CLOUD_GATEWAY_DISPATCH_TASK);
    }

    @Override
    public void processEvent(SimEvent ev) {
        switch (ev.getTag()) {
            case QuantumTags.CLOUD_GATEWAY_DISPATCH_TASK:
                processTaskDispatch(ev);
                break;
            default:
                Log.printlnConcat(getName(), ": unknown event type at Edge Gateway");
        }
    }

    @Override
    protected void processTaskDispatch(SimEvent ev) {
        Log.printlnConcat(CloudSim.clock(), ": ", getName(), " : Dispatching ",getCTaskList().size()," CTasks and ",getQTaskList().size()," QTasks from Edge Gateway to Brokers for processing");
        if(cBroker != null) {
            cBroker.submitCloudletList(getCTaskList());
        }
        if(qBroker != null) {
            qBroker.submitQTaskList(getQTaskList());
        }
    }

    @Override
    public void shutdownEntity() {
        Log.printlnConcat(getName(), " is shutting down...");
    }
}
