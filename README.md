# Minecraft Rap Studio (MRS)

A modular music production studio and hip-hop ecosystem inside Minecraft.

## Foundation milestone
This repository starts with a Fabric mod shell and a Minecraft-independent DAW domain model. The project model uses integer musical ticks (960 PPQ) and immutable records so core logic can be tested without launching Minecraft.

## Target
- Minecraft Java Edition: 26.4.1
- Java: 25
- Fabric Loader: 0.20.1
- Fabric API: 0.170.1+26.4.1

Check the Fabric example project before changing dependency versions.

## Build
Install JDK 25, then generate the Gradle wrapper and build:

```bash
gradle wrapper --gradle-version 9.4.0
./gradlew build
```

Windows: `gradlew.bat build`.

## Architecture rule
The DAW core must not depend on Minecraft, Fabric, UI, audio devices, or networking. The future audio engine is a separate subsystem; Minecraft's sound system is not the professional DAW engine.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) and [docs/ROADMAP.md](docs/ROADMAP.md).
