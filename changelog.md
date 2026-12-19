# Change Log
All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](http://keepachangelog.com/)
and this project adheres to [Semantic Versioning](http://semver.org/).

## [2.0.0] - 2026-12-06 (iQuantum2)
### Added
- Installers that include a Java runtime, iQuantum2 Studio, every example and QPUTwin: a Windows installer
  (`.exe`), macOS disk images for Apple Silicon and Intel Macs (`.dmg`), a Debian/Ubuntu package (`.deb`) and an
  AppImage for other Linux systems, built and tested on clean systems by `.github/workflows/installers.yml`. Installed copies keep their outputs, editable scenarios and
  QPUTwin's Python environment in a per-user folder.
- Quantum communication emulation (`org.iquantum.qcomm`): a few-qubit density-matrix engine, optical channels
  and detectors, eavesdroppers, BB84 with decoy states, Cascade and privacy amplification, E91 with a CHSH test,
  teleportation, superdense coding, entanglement swapping, Wegman–Carter authentication, a QKD link entity on the
  simulation clock, and a ground-truth security audit of every QKD run.
- Quantum security experiments (`org.iquantum.qsecurity`): quantum entity authentication, quantum-readout PUF
  authentication, Wiesner quantum money, and a CHSH Bell test on QPUTwin twins.
- QPUTwin backends (`iquantum-qputwin`): QNodes built from QPUTwin digital twins, QTasks executed through the
  QPUTwin REST API with the twins' hardware-time estimates, counts and fidelity, and a repetition-code
  experiment on twins.
- Quantum network simulation (`org.iquantum.qnet`): fibre channels, quantum memories, repeaters, entanglement
  swapping and purification, decoherence, cutoffs, routing, deadlines and QKD key rates, plus a network side for
  `HybridSimulation`.
- Fault tolerance (`org.iquantum.faulttolerance`): QNode failures and repairs, a fault injector, and a broker
  that retries, checkpoints, waits for repairs and places logical (error-corrected) QTasks.
- Quantum error correction (`org.iquantum.qec`): CSS codes, union-find and lookup-table decoders, Monte-Carlo
  logical error rates, threshold estimation and a surface-code resource planner.
- Scenario files and vector PDF reports (`iquantum-report`, `org.iquantum.report`): `bin/iquantum2 simulate
  <file.yaml|json>` builds a classical cloud, QPUs (calibrated IBM devices or generic ones), a quantum network and
  QKD links from a validated scenario file and runs them on one clock, independently or as a pipeline. A graphics
  engine draws the environment's architecture (hosts and VMs, devices with coupling maps, entanglement routes,
  fibre link budget, QKD links), a timeline, utilisation and network and QKD charts with IBM Carbon icons. It writes
  them as SVG pages and as one vector PDF with embedded fonts, together with `results.csv`, `summary.json` and the
  scenario's SHA-256. Four example scenarios are in `scenarios/`.
- QPUTwin comes with iQuantum2: the `qputwin/` git submodule, installed with uv and started on demand by
  `QPUTwinService` (orchestrator and one worker per twin on local ports, stopped on exit). A QPUTwin already at
  `QPUTWIN_URL` is used instead. Launcher commands `setup`, `qputwin status` and `qputwin start`; the QPUTwin
  examples and live tests start it by themselves.
- Scenario files cover every part of iQuantum2: QPUTwin twins as QNodes (`twin:`, with OpenQASM QTasks), QNode
  failures and recovery (`faults:`, with scheduled outages), logical QTasks planned with the surface code
  (`logical:`), and stand-alone experiments (`experiments:` BB84, E91, teleportation, superdense coding, swapping,
  authentication, PUF, Wiesner money, QEC rates, resource plans, Bell tests on twins). Reports add a reliability and
  digital-twin page, experiment pages and a technical-details page when the architecture is crowded;
  `scenarios/full-stack.yaml` uses everything.
- `HybridSimulation.QuantumSide`: `useFaultTolerance`, `injectFaults`, QNodes with their own scheduler, and
  `nextNodeId`/`nextTaskId` for QNodes and QTasks built elsewhere.
- iQuantum2 Studio (`iquantum-gui`, `bin/iquantum2 gui`): a desktop application to build scenarios in tables or
  YAML, run them in a separate process, read their reports, run every example, manage QPUTwin and run circuits on
  twins, and run single experiments in a lab.
- `QCloudBroker.setPlacementSeed`: seeded lottery placement for reproducible runs.
- `IQuantumLauncher`: lists and runs every CloudSim and iQuantum example, or runs them all.
- A runnable jar (`modules/iquantum-examples/target/iquantum2-2.0.0.jar`) and the `bin/iquantum2` and
  `bin/iquantum2.cmd` launchers: iQuantum2 installs and runs natively with a JDK, without Docker.
- One-command setup: `setup.sh` (Linux, macOS) and `setup.cmd`/`setup.ps1` (Windows) install the missing
  prerequisites with the system's package manager (apt, dnf, yum, pacman, zypper, apk, Homebrew or winget), fetch
  QPUTwin, build, install QPUTwin's Python environment and check the installation. The Maven Wrapper (`mvnw`,
  `mvnw.cmd`) builds without a Maven installation, and the launchers use it when Maven is missing.
- Examples for every new feature, and tests for every new package.
- `HybridSimulation.NetworkSide.seed(long)` and `QuantumNetworkEntity.setSeed(long)` set the random seed of the
  quantum network.

### Changed
- `QNodeSelectionLottery` computes the tickets of all candidates in one pass (linear instead of quadratic in the
  number of QNodes; 16x faster with 1 000 QNodes) with identical tickets, and accepts an optional seed.
- `UnionFindDecoder` grows the smallest clusters first by default (weighted growth) and keeps its graph in flat
  arrays; `QecSimulator` samples errors by geometric skipping and runs on several threads with identical results.
- The build is `org.iquantum:iquantum2:2.0.0`; CloudSim keeps `org.cloudbus.cloudsim:7.0.1`.
- The Docker image and Compose file of the base project are removed; the README explains the native
  installation and how to set up QPUTwin and connect iQuantum2 to it.
- The QPUTwin examples use only the twins that are running, so a QPUTwin with a single twin is enough.
- `QuantumSim.init` and `HybridSimulation` start every simulation from CloudSim's default event gap and an
  empty network topology, so consecutive simulations in one JVM no longer affect each other.
- QTasks can carry named attributes, and QTask schedulers know their QNode.
- Guava 33.7.2 (was 33.2.1), which fixes a high-severity memory-allocation flaw in deserialisation.

### Fixed
- `QNodeSelectionLottery`: when all candidates share one quantum volume or CLOPS value, iQuantum divided by zero, so
  every candidate got 0 tickets and the first QNode won every draw. That attribute now gives everyone full weight.
  A QNode with an identical twin now holds the tickets its attributes earn, instead of the twin count (2). Both
  defects were found through the placements drawn in the new reports. `-Diquantum.legacyLottery=true` (or the
  `legacy` constructor argument) restores the original rules for exact reproduction of iQuantum.
- `FaultTolerantQBroker`: least-loaded selection now counts QTasks dispatched but not yet returned, so QTasks
  dispatched at the same instant spread across QNodes instead of all going to the first one.
- `QkdLinkEntity`: a BB84 block counts as attacked when the eavesdropper was active at any time while it was sent,
  not only when the attack was active at the block's start.
- CloudSim: `NetworkDatacenter` no longer assumes every submitted cloudlet is a `NetworkCloudlet`;
  `TandemAppExample5` now runs to completion.
- QKD: the decoy-state analysis bounds every measured gain by 5 standard deviations (finite-size statistics), so the
  single-photon estimates stay conservative at low counts; the ground-truth audit had shown them 13 % too high at
  150 km.
- CloudSim: `HddVm.getCurrentRequestedMips()` no longer fails for a VM that is still being placed, and events
  addressed to an entity that has already shut down are dropped instead of crashing the engine. CloudSim's
  disk and web examples now run to completion.
- CloudSim's PlanetLab examples run through the launcher even when their traces are inside a jar.
- Tests: EasyMock 5.7.0 (was 5.3.0), so CloudSim's class mocks also work on JDK 25.
- The `seed` of a scenario file now also seeds the quantum network (link attempts, swaps and purification); before,
  every scenario's network used seed 1.
- The bundled QPUTwin is reinstalled when the iQuantum2 folder has been moved. Before, its Python environment still
  pointed at the old folder and the twins could not start (`No module named qputwin_worker`).
- The Windows installer build extracts uv without `unzip`, which the Windows runners no longer provide.
- `bin/iquantum2 simulate` finds a `.qasm` file named in a scenario next to the scenario, as Studio and the guide do;
  before, it looked in the current folder.
- Privacy amplification hashed long keys in quadratic time (a QKD run with 10^9 pulses took 44 minutes); it now
  uses a Karatsuba product over GF(2) for long keys and gives exactly the same keys.
- The quantum brokers and the space-shared and multi-QPU schedulers handled their QTask lists in quadratic time,
  which made runs with a million QTasks take hours; both are now linear, with the same results.
- CloudSim's `ContainerOverbooking` example passed its loop index as the overbooking percentile (0, which is
  invalid) and stopped at once; it now uses 80, like the other container examples.

## [Unreleased]
### Added
- Upcoming changes:

### Changed

## 2021-12-08
### Added
- Tested compatibility for JDK17
- Supported Apple Silicon M1, tested with Zulu OpenJDK 17.0.1+12

### Changed
- Lots of code clean up and performance improvements