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

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.13.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

application {
    mainClass = "ru.cyberbiology.test.MainWindow"
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-Xlint:unchecked")
}

tasks.test {
    useJUnitPlatform()
    jvmArgs("-Djava.awt.headless=true", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8")
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

// Бенчмарк: ./gradlew bench --args="dump" и ./gradlew bench --args="run" (подробности в классе Bench)
tasks.register<JavaExec>("bench") {
    group = "verification"
    description = "Бенчмарк мира: --args=\"dump [seed] [gens] [file]\" или --args=\"run [file] [gens] [warmup] [repeats]\""
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "ru.cyberbiology.test.Bench"
    jvmArgs("-Djava.awt.headless=true", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8")
    workingDir = projectDir
}

tasks.jar {
    archiveBaseName = "world"
    archiveVersion = ""
    manifest {
        attributes["Main-Class"] = application.mainClass
    }
}
