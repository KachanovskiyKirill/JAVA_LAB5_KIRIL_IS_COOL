import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    java
    application
    // kotlin("jvm") — версія задається у Version Catalog (gradle/libs.versions.toml)
    alias(libs.plugins.kotlin.jvm)
    jacoco
}

group = "ua.kpi.comsys"
version = "1.0.0"

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

kotlin {
    // Kotlin і Java компілюються одним JDK 25
    jvmToolchain(25)
    compilerOptions {
        // байткод Java 25 (major version 69); підтримується з Kotlin 2.3.0
        jvmTarget = JvmTarget.JVM_25
        // анотації JSpecify трактуються суворо: порушення null-контракту — помилка компіляції
        freeCompilerArgs.add("-Xjspecify-annotations=strict")
    }
}

dependencies {
    implementation(libs.jspecify)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.jdk8)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

application {
    mainClass = "ua.kpi.comsys.java.HybridApp"
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 25
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("passed", "skipped", "failed")
    }
    finalizedBy(tasks.jacocoTestReport)
}

tasks.jacocoTestReport {
    dependsOn(tasks.test)
}
