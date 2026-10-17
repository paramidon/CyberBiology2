plugins {
    application
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

application {
    mainClass = "ru.cyberbiology.test.MainWindow"
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-Xlint:unchecked")
}

tasks.jar {
    archiveBaseName = "world"
    archiveVersion = ""
    manifest {
        attributes["Main-Class"] = application.mainClass
    }
}
