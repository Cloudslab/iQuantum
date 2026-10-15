# iQuantum on CloudSim 7

iQuantum models quantum computing environments (quantum computers, quantum tasks, quantum
brokers and datacenters, and hybrid cloud/edge workflows). This module runs it **on the CloudSim 7
engine**, so quantum and classical entities share one simulation clock.

It is a port of [iQuantum](https://github.com/Cloudslab/iQuantum). The original toolkit shipped its
own copy of CloudSim 4.0 (`org.iquantum.*`); that copy was dropped and the quantum code now uses
CloudSim 7 directly.

## Modules

| Module | Contents |
|---|---|
| `modules/iquantum` | the library: `org.iquantum.{backends,brokers,datacenters,gateways,policies,tasks,lists,utils,core}` |
| `modules/iquantum-examples` | quantum examples 1-8, hybrid examples 1-4, the experimental Py4J example |
| `dataset/iquantum` | IBM qubit topologies and the MQT quantum task sets used by the examples |

## Build and run

From the repository root (JDK 21 and Maven 3.9, e.g. in the dev container):

```
mvn clean install
mvn exec:java -pl modules/iquantum-examples -Dexec.mainClass=org.iquantum.examples.quantum.iQuantumExample1
mvn exec:java -pl modules/iquantum-examples -Dexec.mainClass=org.iquantum.examples.hybrid.iQuantumHybridExample1
```

The examples read their datasets from `dataset/iquantum` relative to the working directory. Start them
from the repository root, or set `-Diquantum.dataset.dir=/path/to/dataset/iquantum`.

## Writing a simulation

```java
QuantumSim.init(numUsers, Calendar.getInstance(), false);   // was iQuantum.init(...)
QCloudDatacenter dc = new QCloudDatacenter("QDatacenter_0", characteristics);
QBroker broker = new QCloudBroker("QBroker");
broker.submitQTaskList(qtasks);
CloudSim.startSimulation();                                   // was iQuantum.startSimulation()
CloudSim.stopSimulation();
List<QTask> done = broker.getQTaskReceivedList();
```

`QuantumSim.init` calls `CloudSim.init` and registers a `QuantumInformationService`, the registry quantum
datacenters use to announce themselves. CloudSim 7 itself is unchanged.

## One entry point for CloudSim, iQuantum and hybrid runs: `HybridSimulation`

`org.iquantum.hybrid.HybridSimulation` runs your simulation code on CloudSim, on iQuantum, or on both in one
simulation, and lets the two sides exchange data while it runs. See its Javadoc for the full guide and
`HybridSimulationDemo` for a runnable example.

```java
// 1. your own CloudSim / iQuantum code, with the lifecycle handled for you
HybridSimulation.runCloudSim(() -> { /* create entities */ });
HybridSimulation.runIQuantum(() -> { /* create entities */ });

// 2. helpers that build the usual objects
HybridSimulation.runClassical(c -> { c.addDatacenter("dc", 2, 4, 1000, 8192); c.addVms(2, 1000, 2, 1024); c.addCloudlets(10, 40_000, 1); });
HybridSimulation.runQuantum(q -> { QNode n = q.newNode(7, 128, 2600); q.addDatacenter("qdc", n); q.addQTask(4, 52, 3000); });

// 3. hybrid: callbacks run at simulated time and can submit work to either side
HybridSimulation.builder("pipeline")
    .classical(...).quantum(...)
    .onCloudletFinished((cloudlet, session) -> session.quantum().addQTask(...))   // classical -> quantum
    .onQTaskFinished((qtask, session) -> session.classical().addCloudlet(...))    // quantum -> classical
    .run().print(System.out);
```

```
mvn exec:java -pl modules/iquantum-examples -Dexec.mainClass=org.iquantum.examples.hybrid.HybridSimulationDemo -Dexec.args="hybrid"
```

## Migrating code written for the original iQuantum

| Original iQuantum | Now |
|---|---|
| `iQuantum.init(...)` | `QuantumSim.init(...)` |
| `iQuantum.startSimulation()`, `stopSimulation()`, `clock()` | `CloudSim.startSimulation()`, `stopSimulation()`, `clock()` |
| `iQuantumTags.QTASK_*`, `QREGISTER_RESOURCE`, ... (int) | `QuantumTags.*` (enum implementing `CloudSimTags`) |
| `iQuantumTags.END_OF_SIMULATION`, `RESOURCE_CHARACTERISTICS`, ... | `CloudActionTags.*` |
| `org.iquantum.core.SimEntity` / `SimEvent` | `org.cloudbus.cloudsim.core.SimEntity` / `SimEvent` |
| `org.iquantum.utils.Log` (`printLine`, `printConcatLine`) | `org.cloudbus.cloudsim.Log` (`println`, `printlnConcat`) |
| `CTask`, `CBroker`, `CDatacenter` | CloudSim 7 `Cloudlet`, `DatacenterBroker`, `Datacenter` |
| `CCloudBroker`, `CEdgeBroker`, `CCloudDatacenter`, `CEdgeDatacenter` | same names, now in this module, built on CloudSim 7 |
| `broker.submitVmList(...)` | `broker.submitGuestList(...)` |
| `cloudlet.getCloudletStatus() == CTask.SUCCESS` | `cloudlet.getStatus() == Cloudlet.CloudletStatus.SUCCESS` |
| `iQuantum.getQuantumResourceList()` | `QuantumSim.getQuantumResourceList()` |

Not ported: the embedded CloudSim 4.0 classes (CloudSim 7 provides newer versions), and the bundled iFogSim
and CloudSimSDN copies.

## Behavioural notes

- Entity ids shift by one compared with the original toolkit, because the `QuantumInformationService` is a
  regular entity created after CloudSim's own information service. Result tables are otherwise identical.
- `QNodeSelectionLottery` (used when a task has no fixed QNode) draws from an unseeded `Random`, so examples
  5, 7, 8 and hybrid 2, 4 differ between runs, as they did in the original.
- The scheduler rounds task durations up to the 0.01 s event granularity.
