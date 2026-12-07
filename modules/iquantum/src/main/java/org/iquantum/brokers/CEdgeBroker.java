package org.iquantum.brokers;

import org.cloudbus.cloudsim.DatacenterBroker;
import org.cloudbus.cloudsim.Log;
import org.cloudbus.cloudsim.core.CloudActionTags;
import org.cloudbus.cloudsim.core.CloudSim;
import org.cloudbus.cloudsim.core.SimEvent;
import org.iquantum.datacenters.CEdgeDatacenter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * A classical broker that only uses {@link CEdgeDatacenter}s, for hybrid (classical + quantum)
 * simulations.
 *
 * @since iQuantum Toolkit 1.0
 */
public class CEdgeBroker extends DatacenterBroker {

    /**
     * Creates a new broker.
     *
     * @param name the name to be associated with this entity
     */
    public CEdgeBroker(String name) throws Exception {
        super(name);
    }

    @Override
    protected void processResourceCharacteristicsRequest(SimEvent ev) {
        List<Integer> edgeDatacenterIdsList = new ArrayList<>();
        for (Integer datacenterId : CloudSim.getCloudResourceList()) {
            if (CloudSim.getEntity(datacenterId) instanceof CEdgeDatacenter) {
                edgeDatacenterIdsList.add(datacenterId);
            }
        }

        setDatacenterIdsList(edgeDatacenterIdsList);
        setDatacenterCharacteristicsList(new HashMap<>());

        Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": Edge Resource List received with ",
                getDatacenterIdsList().size(), " resource(s)");

        for (Integer datacenterId : getDatacenterIdsList()) {
            sendNow(datacenterId, CloudActionTags.RESOURCE_CHARACTERISTICS, getId());
        }
    }
}
