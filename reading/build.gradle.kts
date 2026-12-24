plugins {
    kotlin("jvm")
}

kotlin {
    jvmToolchain(21)
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
}
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    implementation("org.jsoup:jsoup:1.21.2")
    testImplementation(kotlin("test-junit"))
}

tasks.test {
    // Include the replay parameters in Gradle's task inputs.
    systemProperty("folio.seed", providers.gradleProperty("seed").getOrElse("20261224"))
    systemProperty("folio.cases", providers.gradleProperty("cases").getOrElse("2000"))
}
