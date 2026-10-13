package org.iquantum.brokers;

import org.cloudbus.cloudsim.DatacenterBroker;
import org.cloudbus.cloudsim.Log;
import org.cloudbus.cloudsim.core.CloudActionTags;
import org.cloudbus.cloudsim.core.CloudSim;
import org.cloudbus.cloudsim.core.SimEvent;
import org.iquantum.datacenters.CCloudDatacenter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * A classical broker that only uses {@link CCloudDatacenter}s, for hybrid (classical + quantum)
 * simulations.
 *
 * @since iQuantum Toolkit 1.0
 */
public class CCloudBroker extends DatacenterBroker {

    /**
     * Creates a new broker.
     *
     * @param name the name to be associated with this entity
     */
    public CCloudBroker(String name) throws Exception {
        super(name);
    }

    @Override
    protected void processResourceCharacteristicsRequest(SimEvent ev) {
        List<Integer> cloudDatacenterIdsList = new ArrayList<>();
        for (Integer datacenterId : CloudSim.getCloudResourceList()) {
            if (CloudSim.getEntity(datacenterId) instanceof CCloudDatacenter) {
                cloudDatacenterIdsList.add(datacenterId);
            }
        }

        setDatacenterIdsList(cloudDatacenterIdsList);
        setDatacenterCharacteristicsList(new HashMap<>());

        Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": Cloud Resource List received with ",
                getDatacenterIdsList().size(), " resource(s)");

        for (Integer datacenterId : getDatacenterIdsList()) {
            sendNow(datacenterId, CloudActionTags.RESOURCE_CHARACTERISTICS, getId());
        }
    }
}
