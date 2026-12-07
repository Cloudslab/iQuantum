package org.iquantum.gateways;

import org.cloudbus.cloudsim.DatacenterBroker;
import org.iquantum.brokers.CCloudBroker;
import org.iquantum.brokers.QBroker;
import org.iquantum.brokers.QCloudBroker;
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

public class CloudGateway extends Gateway {
    /** The name of the cloud gateway. */
    protected String name;
    /** List of all Cloudlet submitted to the cloud gateway. */
    protected List<? extends Cloudlet> cTaskList;

    /** List of all QTask submitted to the cloud gateway. */
    protected List<? extends QTask> qTaskList;

    protected CCloudBroker cBroker;

    protected QCloudBroker qBroker;

    public CloudGateway(String name, CCloudBroker cBroker, QCloudBroker qBroker) throws Exception {
        super(name);
        this.cBroker = cBroker;
        this.qBroker = qBroker;
        setCTaskList(new ArrayList<>());
        setQTaskList(new ArrayList<>());
    }

    public CloudGateway(String name, CCloudBroker cBroker) throws Exception {
        super(name);
        this.name = name;
        this.cBroker = cBroker;
        this.qBroker = null;
        setCTaskList(new ArrayList<>());
        setQTaskList(new ArrayList<>());
    }

    public CloudGateway(String name, QCloudBroker qBroker) throws Exception {
        super(name);
        this.name = name;
        this.cBroker = null;
        this.qBroker = qBroker;
        setCTaskList(new ArrayList<>());
        setQTaskList(new ArrayList<>());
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
            case QuantumTags.OFFLOAD_QTASK_FROM_EDGE:
                processQTaskOffload(ev);
                break;
            default:
                Log.printlnConcat(getName(), ": unknown event type at Cloud Gateway");
        }
    }

    private void processQTaskOffload(SimEvent ev) {
        List<QTask> qTaskList = (List<QTask>) ev.getData();
        Log.printlnConcat(CloudSim.clock(), ": ", getName(), " : Offloading ",qTaskList.size()," QTasks from Edge Gateway to Cloud Gateway");
        getQTaskList().addAll(qTaskList);
        sendNow(qBroker.getId(), QuantumTags.OFFLOAD_QTASK_FROM_EDGE, qTaskList);
    }

    @Override
    protected void processTaskDispatch(SimEvent ev) {
        Log.printlnConcat(CloudSim.clock(), ": ", getName(), " : Dispatching ",getCTaskList().size()," CTasks and ",getQTaskList().size()," QTasks from Cloud Gateway to Brokers for processing");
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
