import org.gradle.api.tasks.PathSensitivity
import java.time.Duration

plugins {
    kotlin("jvm") version "2.3.21"
    kotlin("plugin.spring") version "2.3.21" apply false
    kotlin("plugin.jpa") version "2.3.21" apply false
    id("org.springframework.boot") version "4.1.2" apply false
    id("io.spring.dependency-management") version "1.1.7" apply false
    id("org.jlleitschuh.gradle.ktlint") version "15.0.1"
}

allprojects {
    group = "ru.shpakova"
    version = "0.0.1-SNAPSHOT"
}

repositories { mavenCentral() }
kotlin { jvmToolchain(21) }

dependencies {
    testImplementation(project(":contracts"))
    testImplementation("io.grpc:grpc-netty-shaded")
    testImplementation(platform("org.springframework.boot:spring-boot-dependencies:4.1.2"))
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
    testImplementation("org.springframework.security:spring-security-oauth2-jose")
    testImplementation("tools.jackson.module:jackson-module-kotlin")
    testImplementation("org.testcontainers:testcontainers-postgresql:2.0.5")
    testImplementation("org.testcontainers:testcontainers-kafka:2.0.5")
    testImplementation("org.apache.kafka:kafka-clients")
    testRuntimeOnly("org.postgresql:postgresql")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test> { useJUnitPlatform() }

val integrationTest =
    sourceSets.create("integrationTest") {
        compileClasspath += sourceSets.main.get().output
        runtimeClasspath += sourceSets.main.get().output
    }
configurations[integrationTest.implementationConfigurationName].extendsFrom(configurations.testImplementation.get())
configurations[integrationTest.runtimeOnlyConfigurationName].extendsFrom(configurations.testRuntimeOnly.get())

tasks.register<Test>("integrationTest") {
    description = "Runs REST, gRPC, and Kafka scenarios against four JVM services and isolated infrastructure."
    group = "verification"
    testClassesDirs = integrationTest.output.classesDirs
    classpath = integrationTest.runtimeClasspath
    shouldRunAfter(tasks.test)
    useJUnitPlatform()
    timeout.set(Duration.ofMinutes(5))
    for (module in listOf("user-service", "listing-service", "reservation-service", "notification-service")) {
        dependsOn(":" + module + ":bootJar")
        val serviceJar = project(":" + module).layout.buildDirectory.file("libs/app.jar")
        inputs.file(serviceJar).withPropertyName(module + "Jar").withPathSensitivity(PathSensitivity.NONE)
        systemProperty(
            "services." + module + ".jar",
            serviceJar.get().asFile.absolutePath,
        )
    }
}
tasks.named("check") { dependsOn("integrationTest") }
