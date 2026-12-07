package org.iquantum.sim;

import org.cloudbus.cloudsim.*;
import org.cloudbus.cloudsim.core.CloudSim;
import org.cloudbus.cloudsim.provisioners.BwProvisionerSimple;
import org.cloudbus.cloudsim.provisioners.PeProvisionerSimple;
import org.cloudbus.cloudsim.provisioners.RamProvisionerSimple;
import org.iquantum.brokers.QBroker;
import org.iquantum.brokers.QCloudBroker;
import org.iquantum.core.QuantumSim;
import org.iquantum.datacenters.QCloudDatacenter;
import org.iquantum.tasks.QTask;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.iquantum.sim.QuantumTestSupport.GATES;
import static org.iquantum.sim.QuantumTestSupport.line;

/** A classical CloudSim datacenter and a quantum datacenter share one simulation clock. */
class HybridSimulationTest {

    private static final double DELTA = 0.005;

    private static Datacenter classicalDatacenter(String name) throws Exception {
        List<Pe> pes = new ArrayList<>();
        pes.add(new Pe(0, new PeProvisionerSimple(1000)));
        List<Host> hosts = new ArrayList<>();
        hosts.add(new Host(0, new RamProvisionerSimple(2048), new BwProvisionerSimple(10000), 1000000, pes,
                new VmSchedulerTimeShared(pes)));
        DatacenterCharacteristics characteristics = new DatacenterCharacteristics(
                "x86", "Linux", "Xen", hosts, 10.0, 3.0, 0.05, 0.001, 0.0);
        return new Datacenter(name, characteristics, new VmAllocationPolicySimple(hosts), new LinkedList<>(), 0);
    }

    @Test
    void classicalAndQuantumWorkloadsFinishInOneSimulation() throws Exception {
        QuantumSim.init(2, Calendar.getInstance(), false);
        classicalDatacenter("Datacenter_0");
        QCloudDatacenter qDatacenter = QuantumTestSupport.osloDatacenter("QDatacenter_0");

        DatacenterBroker broker = new DatacenterBroker("Broker");
        QBroker qBroker = new QCloudBroker("QBroker");

        List<Vm> vms = new ArrayList<>();
        vms.add(new Vm(0, broker.getId(), 1000, 1, 512, 1000, 10000, "Xen", new CloudletSchedulerSpaceShared()));
        broker.submitGuestList(vms);

        UtilizationModel full = new UtilizationModelFull();
        Cloudlet cloudlet = new Cloudlet(0, 400000, 1, 300, 300, full, full, full);
        cloudlet.setUserId(broker.getId());
        List<Cloudlet> cloudlets = new ArrayList<>();
        cloudlets.add(cloudlet);
        broker.submitCloudletList(cloudlets);

        QTask qtask = new QTask(0, 4, 52, 3000, GATES, line(3));
        qtask.setBrokerId(qBroker.getId());
        qtask.setQNodeId(qDatacenter.getCharacteristics().getQNodeList().get(0).getId());
        List<QTask> qtasks = new ArrayList<>();
        qtasks.add(qtask);
        qBroker.submitQTaskList(qtasks);

        CloudSim.startSimulation();
        CloudSim.stopSimulation();

        List<Cloudlet> doneCloudlets = broker.getCloudletReceivedList();
        assertEquals(1, doneCloudlets.size());
        assertEquals(Cloudlet.CloudletStatus.SUCCESS, doneCloudlets.get(0).getStatus());
        assertEquals(400.01, doneCloudlets.get(0).getFinishTime(), DELTA);

        List<QTask> doneQTasks = qBroker.getQTaskReceivedList();
        assertEquals(1, doneQTasks.size());
        assertEquals(QTask.SUCCESS, doneQTasks.get(0).getQTaskStatus());
        assertEquals(60.01, doneQTasks.get(0).getFinishTime(), DELTA);
    }
}
