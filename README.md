## About

CyberBiology - life simulator on computer

## Requirements

JDK 25 (e.g. Amazon Corretto 25). Gradle itself is provided by the wrapper (`gradlew`, Gradle 9.8.1).

## Build

Build the jar (`build/libs/world.jar`):
```bash
./gradlew build
```

On Windows use `gradlew.bat build`.

## Run

```bash
./gradlew run
```

or, after build:
```bash
java -jar build/libs/world.jar
```

## Documentation

- [Roadmap](docs/ROADMAP.md)
- [Evolution roadmap](docs/EVOLUTION_ROADMAP.md)
