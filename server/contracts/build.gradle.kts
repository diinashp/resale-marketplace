plugins {
    `java-library`
    kotlin("jvm")
    id("com.google.protobuf") version "0.10.1"
    id("org.jlleitschuh.gradle.ktlint")
}

repositories {
    mavenCentral()
}

kotlin {
    jvmToolchain(21)
}

val grpcVersion = "1.84.1"
val grpcKotlinVersion = "1.4.3"
val protobufVersion = "4.30.2"

dependencies {
    api(platform("io.grpc:grpc-bom:$grpcVersion"))
    api("io.grpc:grpc-protobuf")
    api("io.grpc:grpc-stub")
    api("io.grpc:grpc-kotlin-stub:$grpcKotlinVersion")
    api("com.google.protobuf:protobuf-java:$protobufVersion")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")

    compileOnly("javax.annotation:javax.annotation-api:1.3.2")
}

protobuf {
    protoc {
        artifact = "com.google.protobuf:protoc:$protobufVersion"
    }

    plugins {
        create("grpc") {
            artifact = "io.grpc:protoc-gen-grpc-java:$grpcVersion"
        }

        create("grpckt") {
            artifact =
                "io.grpc:protoc-gen-grpc-kotlin:$grpcKotlinVersion:jdk8@jar"
        }
    }

    generateProtoTasks {
        all().forEach { task ->
            task.plugins {
                create("grpc")
                create("grpckt")
            }
        }
    }
}

ktlint {
    filter {
        exclude { element ->
            element.file.invariantSeparatorsPath.contains("/build/")
        }
    }
}
