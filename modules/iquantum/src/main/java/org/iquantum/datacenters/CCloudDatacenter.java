package org.iquantum.datacenters;

import org.cloudbus.cloudsim.Datacenter;
import org.cloudbus.cloudsim.DatacenterCharacteristics;
import org.cloudbus.cloudsim.Storage;
import org.cloudbus.cloudsim.VmAllocationPolicy;

import java.util.List;

/**
 * A classical datacenter located in the cloud. It marks the datacenters a
 * {@link org.iquantum.brokers.CCloudBroker} is allowed to use in hybrid (classical + quantum)
 * simulations.
 *
 * @since iQuantum Toolkit 1.0
 */
public class CCloudDatacenter extends Datacenter {

    /**
     * Creates a classical cloud datacenter.
     *
     * @see Datacenter#Datacenter(String, DatacenterCharacteristics, VmAllocationPolicy, List, double)
     */
    public CCloudDatacenter(
            String name,
            DatacenterCharacteristics characteristics,
            VmAllocationPolicy vmAllocationPolicy,
            List<Storage> storageList,
            double schedulingInterval) throws Exception {
        super(name, characteristics, vmAllocationPolicy, storageList, schedulingInterval);
    }
}
