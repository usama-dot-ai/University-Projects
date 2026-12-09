# Network Traffic and Threat Analyzer

A Java-based network traffic analysis and threat detection application developed as a **5th Semester Parallel and Distributed Computing (PDC) project**. The system analyzes network packets from PCAP files, applies different processing approaches, identifies potentially suspicious traffic, and presents analysis results through an interactive graphical dashboard.

## Overview

Network Traffic and Threat Analyzer combines network packet collection, parsing, parallel processing, threat detection, and data visualization into a single application.

The application allows users to load PCAP files, process captured network packets using different processing approaches, analyze packet information, and view detected threats and traffic statistics through a Java Swing dashboard.

The project also includes a native CUDA-based classifier with Java Native Interface (JNI) integration to support GPU-oriented processing.

## Key Features

- **PCAP File Analysis:** Load and analyze network traffic captured in PCAP files.
- **Packet Parsing:** Extract and organize relevant network packet information.
- **Multiple Processing Approaches:** Process packet data using Sequential, Multithreaded, Fork/Join, and CUDA modes.
- **Threat Detection:** Analyze packet information and identify potentially suspicious network activities.
- **Threat Classification:** Categorize analysis results using the implemented threat classification logic.
- **Interactive Dashboard:** View packet information, alerts, and traffic summaries through a dark-themed graphical interface.
- **Alert Filtering:** Filter and review detected alerts.
- **Traffic Statistics:** View relevant traffic and protocol summaries.
- **CSV Export:** Export analysis results for further examination.
- **CUDA Integration:** Includes a native CUDA classifier connected to Java through JNI.

## System Architecture

The application consists of three major development modules:

```text
                  PCAP File
                      |
                      v
          +-------------------------+
          | Traffic Collection &    |
          | Packet Parsing          |
          |       Member 1          |
          +-------------------------+
                      |
                      v
          +-------------------------+
          | Parallel Processing     |
          | Engine                  |
          |       Member 2          |
          +-------------------------+
                      |
          +-----------+-----------+
          |           |           |
          v           v           v
      Sequential  Multithreaded  Fork/Join
          |
          v
      CUDA Processing
          |
          v
          +-------------------------+
          | Threat Detection &      |
          | Classification          |
          |       Member 3          |
          +-------------------------+
                      |
                      v
          +-------------------------+
          | Java Swing Dashboard    |
          | Alerts & Statistics     |
          +-------------------------+
```

*Note: The diagram represents the logical processing workflow. Refer to the source code for the actual implementation and integration details.*

## Processing Approaches

The project incorporates multiple approaches to process network packet data.

| Approach | Description |
|---|---|
| Sequential | Processes packets one after another and serves as a baseline. |
| Multithreaded | Uses multiple threads to handle processing tasks concurrently. |
| Fork/Join | Divides larger processing tasks into smaller subtasks and combines their results. |
| CUDA | Includes a native CUDA-based classifier with Java JNI integration. |

These approaches provide different ways to handle packet processing within the application.

## Threat Detection and Dashboard

The threat detection module analyzes processed packet information and categorizes the results according to the implemented classification logic.

The Java Swing dashboard provides an interface for interacting with the application and reviewing analysis results.

Dashboard functionality includes:

- PCAP file selection
- Packet information table
- Threat and alert visualization
- Alert filtering
- Traffic summaries
- Protocol and threat statistics
- Processing mode selection
- Analysis controls
- CSV export

## Technologies Used

| Technology | Purpose |
|---|---|
| Java | Main application development |
| Java Swing | Graphical user interface |
| Java Concurrency APIs | Multithreaded processing |
| Fork/Join Framework | Divide-and-conquer processing |
| CUDA / C++ | Native CUDA classifier |
| JNI | Communication between Java and native code |
| PCAP Parsing Library | Reading and extracting network packet information |
| CSV | Exporting analysis results |

*The exact dependencies and library versions are defined in the project configuration and source files.*

## Team Contributions

The project was developed by a three-member team, with each member responsible for a major component.

### Member 1 — Traffic Collection and Parsing

**Responsibilities:**
- Implemented PCAP file handling.
- Developed network packet reading and parsing functionality.
- Extracted relevant packet information.
- Organized packet data into a structured format.
- Prepared parsed data for the processing engine.

### Member 2 — Parallel Processing Engine

**Responsibilities:**
- Implemented sequential packet processing.
- Developed multithreaded processing.
- Implemented Fork/Join-based processing.
- Integrated the different processing approaches.
- Managed processing tasks and results.

### Member 3 — Threat Detection and Presentation

**Responsibilities:**
- Implemented and updated threat classification logic.
- Developed the Java Swing dashboard.
- Integrated the dashboard with the processing and detection pipeline.
- Implemented packet analysis and result presentation.
- Added alert filtering, traffic summaries, and CSV export functionality.
- Developed the native CUDA classifier and JNI integration.
- Implemented the CUDA CPU fallback mechanism.

## Project Structure

The main project directory is organized into the following components:

```text
NetworkTrafficThreatAnalyzer/
│
├── src/
│   └── main/
│       └── java/
│           └── com/
│               └── networkthreatanalyzer/
│                   ├── ui/
│                   │   ├── Dashboard.java
│                   │   └── Analysis.java
│                   │
│                   └── detection/
│                       └── ThreatCategory.java
│
├── cuda/
│   ├── packet_cuda.cu
│   └── build.cmd
│
├── [Other source files and project dependencies]
│
└── README.md
```

The structure above highlights important components. Additional directories and files are part of the complete project.

## Application Workflow

The general application workflow is:

1. Launch the application.
2. Select a PCAP file containing captured network traffic.
3. Load and parse the network packets.
4. Select an available processing approach.
5. Execute packet processing and analysis.
6. Analyze packet information through the threat detection module.
7. View packet details, alerts, and traffic statistics in the dashboard.
8. Filter alerts and review suspicious activities.
9. Export analysis results to CSV.

## CUDA Implementation and Limitations

The project includes a native CUDA classifier implemented in `packet_cuda.cu`, with Java integration through JNI.

A Windows build script, `build.cmd`, is also included for the native CUDA component.

**Hardware limitation:** The development laptop used for this project has Intel Iris Xe graphics rather than an NVIDIA CUDA-capable GPU. The CPU fallback mechanism was tested, but actual NVIDIA GPU execution was not verified.

Therefore, the presence of CUDA source code and JNI integration should not be interpreted as verified GPU execution or benchmarked GPU acceleration.

## Testing

The project was developed and checked across its major components, including:

- PCAP file loading and packet parsing.
- Different packet processing approaches.
- Threat classification and detection results.
- Dashboard functionality.
- Alert filtering and traffic summaries.
- CSV export.
- Integration between processing and detection modules.
- CUDA CPU fallback.

Actual performance comparisons and GPU benchmarks should be considered only where supported by verified test results.

## Future Improvements

Potential improvements include:

- Testing CUDA execution on supported NVIDIA hardware.
- Conducting detailed processing performance benchmarks.
- Optimizing packet processing for larger PCAP files.
- Expanding threat detection and classification capabilities.
- Adding support for additional network traffic analysis features.

## Academic Information

**Project:** Network Traffic and Threat Analyzer  
**Course:** Parallel and Distributed Computing (PDC)  
**Semester:** 5th Semester  
**Project Type:** University Group Project

---

**Developed as part of the Parallel and Distributed Computing course project.**
