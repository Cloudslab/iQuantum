package org.iquantum.core;

import org.cloudbus.cloudsim.Log;
import org.cloudbus.cloudsim.core.CloudActionTags;
import org.cloudbus.cloudsim.core.SimEntity;
import org.cloudbus.cloudsim.core.SimEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * A registry of quantum resources, the quantum counterpart of CloudSim's
 * {@link org.cloudbus.cloudsim.core.CloudInformationService}. Quantum datacenters register
 * themselves here with {@link QuantumTags#QREGISTER_RESOURCE} and brokers ask for the list of
 * registered datacenters with {@link QuantumTags#QRESOURCE_LIST}.
 * <p>
 * The service is created by {@link QuantumSim#init}; it is a plain CloudSim entity, so the
 * CloudSim core is left untouched.
 *
 * @author Hoa Nguyen (original ResourceInformationService)
 * @since iQuantum Toolkit 1.0
 */
public class QuantumInformationService extends SimEntity {

    /** The name under which the service is registered in the simulation. */
    public static final String NAME = "QuantumInformationService";

    /** The ids of the registered quantum datacenters. */
    private final List<Integer> qresList = new ArrayList<>();

    /**
     * Creates the service. CloudSim must have been initialised before.
     */
    public QuantumInformationService() {
        super(NAME);
    }

    @Override
    public void processEvent(SimEvent ev) {
        if (ev.getTag() == QuantumTags.QREGISTER_RESOURCE) {
            qresList.add((Integer) ev.getData());
        } else if (ev.getTag() == QuantumTags.QRESOURCE_LIST) {
            // the data is the id of the entity that asked; send the list back to it
            int id = (Integer) ev.getData();
            super.send(id, 0L, ev.getTag(), qresList);
        } else {
            processOtherEvent(ev);
        }
    }

    /**
     * Gets the ids of all registered quantum datacenters.
     *
     * @return the list of ids
     */
    public List<Integer> getQList() {
        return qresList;
    }

    @Override
    public void shutdownEntity() {
        super.shutdownEntity();
        Log.printlnConcat(getName(), ": Notify all quantum entities for shutting down.");
        for (int id : qresList) {
            super.send(id, 0L, CloudActionTags.END_OF_SIMULATION);
        }
        qresList.clear();
    }

    /**
     * Process non-default received events that aren't processed by the
     * {@link #processEvent(SimEvent)} method.
     *
     * @param ev a SimEvent object
     */
    protected void processOtherEvent(SimEvent ev) {
        if (ev == null) {
            Log.printlnConcat(getName(), ".processOtherEvent(): Error - an event is null.");
            return;
        }
        Log.printlnConcat(getName(), ".processOtherEvent(): Unable to handle a request from ",
                org.cloudbus.cloudsim.core.CloudSim.getEntityName(ev.getSource()),
                " with event tag = ", ev.getTag());
    }
}
