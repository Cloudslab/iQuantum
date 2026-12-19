<div align="center">

# iQuantum2: An Integrated Toolkit with Multi-Architecture, Networking and Fault-Tolerance for Next-Generation Quantum Computing

[![Documentation](https://img.shields.io/badge/docs-iQuantum%202.0-0B3D78?logo=materialformkdocs&logoColor=white)](https://koustavmondal.com/iquantum2-docs/)
[![Release](https://img.shields.io/badge/release-2.0.0-0B7285)](changelog.md)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE)
[![QPUTwin](https://img.shields.io/badge/QPUTwin-arXiv%3A2612.00700-b31b1b?logo=arxiv&logoColor=white)](https://arxiv.org/abs/2612.00700)
<br>
![Java](https://img.shields.io/badge/java-21%2B-ED8B00?logo=openjdk&logoColor=white)
![CloudSim](https://img.shields.io/badge/CloudSim-7.0.1-2E5AA8)
![Tests](https://img.shields.io/badge/tests-358%20passing-brightgreen)
![Examples](https://img.shields.io/badge/examples-114-6f42c1)

**[📖 Documentation](https://koustavmondal.com/iquantum2-docs/)** &nbsp;·&nbsp;
**[🚀 Quick start](#quick-start)** &nbsp;·&nbsp;
**[📊 Results](#results-at-a-glance)** &nbsp;·&nbsp;
**[📚 Publications](#publications)**

<sub>Quantum Cloud Computing and Distributed Systems (qCLOUDS) Laboratory · School of Computing and Information Systems · The University of Melbourne</sub>

</div>

---

**iQuantum2** is the second major release of **iQuantum**, the open-source **discrete-event toolkit** for quantum computing environments introduced in [*Software: Practice and Experience* (2024)](https://doi.org/10.1002/spe.3331). It moves iQuantum to CloudSim 7, supports all of CloudSim 7, and simulates classical clouds, quantum processors offered as cloud services, quantum repeater networks, quantum communication and fault-tolerant execution, all on **one clock**. Everything iQuantum 1.0 offers keeps working, and iQuantum 1.0 itself stays on the [`iquantum-1.0.0`](https://github.com/Cloudslab/iQuantum/tree/iquantum-1.0.0) branch.

With it you can study how quantum and classical resources work together: where QTasks are placed, how long they wait and run, how entanglement and keys flow across a network, and what happens when QPUs fail.

| Layer | What iQuantum2 models |
|---|---|
| Classical cloud | The complete CloudSim 7.0.1 engine: VMs, containers, network topologies, power-aware hosts |
| Quantum cloud | Quantum datacenters, QNodes, QTasks, brokers and gateways; QTasks run on digital twins of seven commercial QPUs |
| Quantum networks | Heralded entanglement, repeaters with swapping, purification, memory decoherence and routing |
| Quantum communication | BB84 with decoy states, E91, teleportation, superdense coding and authentication, on an exact density-matrix engine |
| Fault tolerance | Repetition, Steane, Shor and surface codes with decoders; QPU failures, retries and checkpoints |

### QPUTwin integration

iQuantum2 runs QTasks on **[QPUTwin](https://github.com/Cloudslab/QPUTwin)** ([arXiv:2612.00700](https://arxiv.org/abs/2612.00700)), calibration-faithful digital twins of seven commercial trapped-ion and superconducting QPUs. Each twin becomes a QNode: a QTask's OpenQASM circuit runs on the twin, which returns counts, fidelity and the hardware time that iQuantum places on its clock. QPUTwin comes as a submodule, is installed by the setup script and starts on demand.

### Quantum network communication

Repeater networks share the same clock: links over fibre create heralded entanglement, which is swapped, purified and routed while it decays in quantum memories. On top of them, QKD links run BB84 with decoy states and E91 with a CHSH test, distil keys for encrypted classical transfers, and are audited against what the eavesdropper actually learned. Teleportation and superdense coding are also included.

## Documentation

> [!TIP]
> **Full documentation: [iQuantum2 documentation](https://koustavmondal.com/iquantum2-docs/)**: installation, guides for every feature and the Studio application, the physics and the research results.

| Start here | |
|---|---|
| [Getting started](https://koustavmondal.com/iquantum2-docs/getting-started/) | installation, quick start, example catalogue |
| [Concepts](https://koustavmondal.com/iquantum2-docs/concepts/) | architecture, the shared clock, networks, communication, security, error correction, twins |
| [User guide](https://koustavmondal.com/iquantum2-docs/guide/) | scenarios and reports, Studio, hybrid simulations, QKD, fault tolerance, QPUTwin |
| [Research](https://koustavmondal.com/iquantum2-docs/research/) | validation, state-of-the-art comparison, stress testing, limitations |

## Highlights

* **Digital twins in the loop.** QTasks execute on the calibration-faithful QPUTwin twins, so their run time and fidelity are computed, not assumed. QPUTwin is bundled and starts by itself.
* **Ground-truth security audit.** The simulator knows what an eavesdropper really learned, so it checks every accepted QKD key against that truth.
* **QKD-secured workflows.** QKD links distil key on the simulation clock and hand it to encrypted transfers, so key rate and attacks become system metrics.
* **Scenarios to reports.** Describe an environment in YAML, run it from the command line or **iQuantum2 Studio**, and get a vector PDF report with every result.

![iQuantum2 architecture](https://koustavmondal.com/iquantum2-docs/assets/diagrams/readme/architecture.png)

## Quick start

**Installers.** Every [release](https://github.com/Cloudslab/iQuantum/releases) has installers that bring their own Java runtime, iQuantum2 Studio, all 114 examples and QPUTwin, so nothing else needs to be installed (QPUTwin downloads its Python packages once, the first time a twin is used):

| System | Download | Then |
|---|---|---|
| Windows 10 and 11 | `iQuantum-2.0.0-windows-x64.exe` | open **iQuantum2 Studio** from the Start menu; the command line is `iquantum2.exe` in `C:\Program Files\iQuantum2` |
| macOS, Apple Silicon | `iQuantum-2.0.0-macos-arm64.dmg` | drag **iQuantum2 Studio** to Applications; the command line is `/Applications/iQuantum2 Studio.app/Contents/MacOS/iquantum2` |
| macOS, Intel | `iQuantum-2.0.0-macos-x64.dmg` | the same as on Apple Silicon |
| Debian, Ubuntu | `iquantum_2.0.0_amd64.deb` | `sudo apt install ./iquantum_2.0.0_amd64.deb`, then `iquantum2-studio` or `iquantum2` |
| Other Linux | `iQuantum-2.0.0-x86_64.AppImage` | `chmod +x` it and run it: without arguments it opens Studio, with arguments it is `iquantum2` |

The installers are not code-signed yet. On Windows, SmartScreen asks you to confirm the first start; on macOS, allow the app once in **System Settings → Privacy & Security → Open Anyway**.

**From source:**

```bash
git clone --recurse-submodules https://github.com/Cloudslab/iQuantum.git iQuantum2 && cd iQuantum2
./setup.sh          # Linux and macOS
setup.cmd           # Windows: cmd, PowerShell, or double-click it in Explorer
```

The setup script installs a missing JDK 21+, Git or uv after asking, builds with the Maven Wrapper (no Maven needed), installs QPUTwin and checks the result. Options: `--yes`, `--with-tests`, `--no-qputwin`, `--no-check`. Then:

```bash
bin/iquantum2 gui                                    # iQuantum2 Studio
bin/iquantum2 simulate scenarios/full-stack.yaml     # a full scenario, as a PDF report
bin/iquantum2 run QkdAttackExample                   # BB84 under attack, with the audit
bin/iquantum2 list                                   # all 114 examples
```

Manual installation and use as a Maven library are in the [installation guide](https://koustavmondal.com/iquantum2-docs/getting-started/installation/).

## Simulate your own environment

Describe the environment in YAML (or JSON); iQuantum simulates it and writes a report. No Java needed.

```yaml
name: My hybrid environment
seed: 7
workflow: pipeline                     # classical -> network -> quantum
classical:
  datacenters: [{name: Cloud-DC, hosts: 2, pes_per_host: 4, mips_per_pe: 2000}]
  vms: [{count: 4, mips: 2000}]
  cloudlets: [{count: 8, length_mi: 40000}]
network:
  nodes: [{name: LabA, coherence_s: 1.0}, {name: LabB, coherence_s: 1.0}]
  links: [{a: LabA, b: LabB, km: 30}]
  requests: [{from: LabA, to: LabB, pairs: 20, min_fidelity: 0.8}]
quantum:
  datacenters: [{name: Quantum-DC, nodes: [{name: Forte, twin: ionq_forte}, {name: Oslo, ibm: ibm_oslo}]}]
  qtasks: [{count: 12, qubits: 5, layers: 60, shots: 2048}]
qkd:
  - {name: Lab-to-QPU, km: 25, eavesdropper: {strategy: intercept_resend, from_s: 3, until_s: 6}}
```

```bash
bin/iquantum2 simulate my-env.yaml     # writes output/my-env/: report.pdf, figures/*.svg, results.csv, summary.json
```

Scenarios can also add QPU failures (`faults:`), error-corrected workloads (`logical:` QTasks) and stand-alone experiments such as BB84, E91, teleportation and Bell tests on twins. See the [scenario guide](https://koustavmondal.com/iquantum2-docs/guide/scenarios/).

## iQuantum2 Studio

A desktop application to build, run and read scenarios: `bin/iquantum2 gui`, or double-click the jar.

| Screen | What it does |
|---|---|
| **Build** | Build a scenario in forms or as YAML, with every key checked as you type |
| **Run** | Run it in its own JVM, with live output |
| **Report** | Read the PDF pages, filter every result row, see the summary |
| **Examples** | Search and run any of the 114 examples |
| **QPUTwin** | Start the twins, send OpenQASM circuits and see the measured probabilities |
| **Lab** | Run any single experiment with every parameter as a field |

![Studio: building a scenario](https://koustavmondal.com/iquantum2-docs/assets/studio/02-build-general.png)

## QPUTwin digital twins

[QPUTwin](https://github.com/Cloudslab/QPUTwin) comes with iQuantum2 as the `qputwin/` submodule and **starts by itself** whenever a scenario, an example or Studio needs a twin.

| Twin | Device | Technology | Qubits |
|---|---|---|---|
| `quantinuum_helios` | Quantinuum Helios | trapped ion, all-to-all | 98 |
| `ionq_forte` | IonQ Forte | trapped ion, all-to-all | 36 |
| `rigetti_ankaa_3` | Rigetti Ankaa-3 | superconducting | 84 |
| `iqm_emerald` | IQM Emerald | superconducting | 54 |
| `ibm_heron` | IBM Heron r3 | superconducting | 156 |
| `ibm_nighthawk` | IBM Nighthawk | superconducting | 120 |
| `google_willow` | Google Willow | superconducting | 105 |

The simulation clock advances by each twin's hardware-time estimate, and every QTask carries its measured counts and, optionally, its fidelity. Set `QPUTWIN_URL` to use a QPUTwin that is already running.

## Examples

`bin/iquantum2 list` shows all 114 examples: 83 from CloudSim 7, 14 from iQuantum and 17 for the new features.

| Area | Examples |
|---|---|
| Quantum communication and QKD | `QkdDistanceExample` · `QkdAttackExample` · `EntanglementQkdExample` · `QuantumCommunicationExample` |
| Quantum security | `QuantumAuthenticationExample` · `QuantumSecuredCloudExample` |
| Quantum networks | `QuantumNetworkExample1` · `QuantumNetworkExample2` · `DistributedQuantumComputingExample` |
| Fault tolerance and QEC | `FaultToleranceExample1` · `FaultToleranceExample2` · `QecExample1` |
| Digital twins | `QPUTwinExample1`–`3` · `QPUTwinChshExample` · `QPUTwinHybridExample` |
| Quantum and hybrid | `iQuantumExample1`–`8` · `iQuantumHybridExample1`–`4` · `HybridSimulationDemo` |
| CloudSim 7 | `CloudSimExample1`–`8`, network, container, power, web and more |

Run the tests with `./mvnw test` (363 tests).

## Results at a glance

Evaluated against iQuantum, NetSquid, SeQUeNCe, QuNetSim, Stim, PyMatching 2, Qiskit Aer and analytic theory ([details](https://koustavmondal.com/iquantum2-docs/research/comparison/)):

* **iQuantum.** All 1 152 deterministic rows identical, the published sample reproduced exactly, 95× faster with 100 000 QTasks and 16× faster at 1 000 QNodes.
* **Twins vs. attribute model.** On 63 QTasks, iQuantum's `layers × shots / CLOPS` model departs from the twins' hardware-time estimates by up to 6.7× and has no fidelity; the twins report fidelities down to 0.26.
* **Twins vs. hardware.** Against GHZ states measured on IBM Nighthawk and Heron r3, IQM Emerald and Rigetti Ankaa-3, the twins miss absolute fidelity by −0.18 to +0.61 and keep the order of the two IBM devices but rank IQM Emerald below IBM Nighthawk, the reverse of the hardware, so their results are predictions of each device's calibrated model.
* **SeQUeNCe and QuNetSim.** Swap fidelity exact to 3.3 × 10⁻¹⁰, 48–1 233× faster per delivered pair than SeQUeNCe, and 552–13 273× more protocol runs per second than QuNetSim.
* **Stim + PyMatching 2.** Union-find threshold 0.091 against 0.095 for MWPM, at 0.56–1.15× PyMatching's per-core throughput across two runs.
* **Audit.** A photon-number-splitting attack left Eve 62 % of the raw key that a no-decoy analysis accepted; the audit flagged it.

## Publications

Publications related to iQuantum:

1. Koustav Kumar Mondal and Rajkumar Buyya. **QPUTwin: Calibration-Faithful, Service-Oriented Digital Twins of Trapped-Ion and Superconducting Quantum Processors.** arXiv:2612.00700, 2026. [arXiv](https://arxiv.org/abs/2612.00700)
2. Hoa T. Nguyen, Muhammad Usman and Rajkumar Buyya. **iQuantum: A Toolkit for Modeling and Simulation of Quantum Computing Environments.** *Software: Practice and Experience*, 54(6):1141–1171, 2024. [doi:10.1002/spe.3331](https://doi.org/10.1002/spe.3331)
3. Hoa T. Nguyen, Muhammad Usman and Rajkumar Buyya. **iQuantum: A Case for Modeling and Simulation of Quantum Computing Environments.** *Proceedings of the 2023 IEEE International Conference on Quantum Software (QSW)*, pages 21–30, Chicago, USA, 2023. [doi:10.1109/QSW59989.2023.00013](https://doi.org/10.1109/QSW59989.2023.00013)
4. Remo Andreoli, Jie Zhao, Tommaso Cucinotta and Rajkumar Buyya. **CloudSim 7G: An Integrated Toolkit for Modeling and Simulation of Future Generation Cloud Computing Environments.** *Software: Practice and Experience*, 55(6):1041–1058, 2025. [doi:10.1002/spe.3413](https://doi.org/10.1002/spe.3413)
5. Rodrigo N. Calheiros, Rajiv Ranjan, Anton Beloglazov, César A. F. De Rose and Rajkumar Buyya. **CloudSim: A Toolkit for Modeling and Simulation of Cloud Computing Environments and Evaluation of Resource Provisioning Algorithms.** *Software: Practice and Experience*, 41(1):23–50, 2011. [doi:10.1002/spe.995](https://doi.org/10.1002/spe.995)

## Maintainer

iQuantum2 is maintained by **Koustav Kumar Mondal** ([koustav@koustavmondal.com](mailto:koustav@koustavmondal.com)).

## License

Apache License 2.0; see [LICENSE](LICENSE). The bundled CloudSim 7.0.1 source files keep their original licence headers.

<div align="center">
<sub>Quantum Cloud Computing and Distributed Systems (qCLOUDS) Laboratory · The University of Melbourne</sub>
</div>
