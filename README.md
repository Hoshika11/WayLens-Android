# WayLens AI – Assistive Visual Intelligence System

**An AI-powered Android application designed to help visually impaired individuals understand their surroundings through real-time visual assistance and spoken feedback.**

## Overview

WayLens AI is an Android-based assistive technology project developed as part of my B.Tech in Artificial Intelligence and Data Science.

The application combines computer vision, object detection, optical character recognition (OCR), and text-to-speech technologies to provide users with information about their surrounding environment through a smartphone camera.

The primary objective is to improve environmental awareness and accessibility by converting visual information into understandable spoken feedback.

## Problem Statement

Visually impaired individuals may face challenges identifying nearby objects, understanding environmental text, and becoming aware of potential obstacles in their surroundings.

WayLens AI explores how artificial intelligence and mobile technologies can help address these challenges by providing real-time visual information through audio feedback.

## Key Features

- **Real-Time Object Detection:** Identifies objects and people using the YOLO11n object detection model.
- **Text Recognition (OCR):** Recognises visible text using Google ML Kit.
- **Camera Integration:** Uses CameraX to capture camera input for visual processing.
- **Spoken Feedback:** Converts recognised information and alerts into speech using Android Text-to-Speech (TTS).
- **Path Awareness:** Provides environmental alerts to help users understand nearby objects and conditions.
- **Audio Alerts:** Includes alerts such as:
  - "Path clear ahead"
  - "Warning"
  - "Person directly ahead"

## Technologies Used

| Technology | Purpose |
|---|---|
| Kotlin | Android application development |
| Jetpack Compose | User interface development |
| CameraX | Camera input and integration |
| YOLO11n | Object detection |
| Google ML Kit | Text recognition (OCR) |
| Android Text-to-Speech | Spoken feedback |
| Android Studio | Development environment |
| Git & GitHub | Version control and project hosting |

## System Workflow

1. The smartphone camera captures the surrounding environment.
2. CameraX provides camera input to the application.
3. YOLO11n processes visual input for object detection.
4. Google ML Kit performs text recognition when applicable.
5. The application processes the available visual information and generates relevant feedback.
6. Android Text-to-Speech converts supported information and alerts into audio output.

## Project Structure

```text
WayLens-Android/
│
├── app/
│   └── src/
│       └── main/
│           ├── java/
│           ├── res/
│           └── AndroidManifest.xml
│
├── gradle/
├── build.gradle.kts
├── gradle.properties
├── settings.gradle.kts
├── gradlew
├── gradlew.bat
├── yolo11n.onnx
└── yolo11n.pt
```

*Note: This is a high-level project structure. Refer to the repository for the complete source code and actual package organisation.*

## Getting Started

### Prerequisites

- Android Studio
- Android SDK
- Kotlin-compatible development environment
- Git

### Setup Instructions

1. Clone the repository:

```bash
git clone https://github.com/Hoshika11/WayLens-Android.git
```

2. Open the cloned project in Android Studio.

3. Allow Gradle to sync and resolve the project configuration.

4. Connect a compatible Android device or configure an emulator.

5. Build and run the application using Android Studio.

*Camera access and other required permissions must be granted for the corresponding features.*

## Project Development

WayLens AI was developed through multiple implementation milestones, with M12 representing the completed and stabilised project version.

The development involved integrating Android application components with AI-based visual processing and accessibility features.

The final project was built, backed up, and pushed to GitHub.

## Screenshots

Application screenshots can be added here to demonstrate:

- Main application interface
- Camera and object detection
- Text recognition
- Spoken feedback and environmental alerts

## Applications and Potential Impact

WayLens AI demonstrates how AI-powered computer vision and mobile application development can contribute to accessibility-focused solutions.

The technologies explored in this project also have potential applications in:

- Computer vision systems
- Intelligent visual monitoring
- AI-based inspection
- Image processing
- Real-time environmental analysis
- Accessibility technology

## Limitations

WayLens AI is an assistive awareness prototype and should not be considered a replacement for a white cane, guide dog, or other established mobility assistance methods.

Its outputs may be affected by camera quality, lighting, object visibility, and model accuracy. Users should continue to rely on established mobility and safety practices.

## Future Improvements

- Further improve object detection accuracy and performance.
- Expand environmental awareness capabilities.
- Enhance speech feedback and accessibility.
- Optimise real-time processing for different Android devices.
- Conduct further physical-device testing and usability evaluation.

## Developer

**Hoshika V**  
B.Tech – Artificial Intelligence and Data Science  
Chennai Institute of Technology

GitHub: [Hoshika11](https://github.com/Hoshika11)

Project Repository: [WayLens AI – Android](https://github.com/Hoshika11/WayLens-Android)

---

*WayLens AI – Exploring the possibilities of artificial intelligence for a more accessible world.*ial intelligence for a more accessible world.
