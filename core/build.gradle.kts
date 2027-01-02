plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    api(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}

val contentDir = rootDir.resolve("content")

tasks.test {
    inputs.dir(contentDir)
    systemProperty("content.dir", contentDir.path)
    systemProperty("golden.dir", projectDir.resolve("src/test/resources/golden").path)
    systemProperty("saves.dir", projectDir.resolve("src/test/resources/saves").path)
    systemProperty("golden.update", providers.gradleProperty("updateGolden").getOrElse("false"))
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

tasks.register<JavaExec>("balanceReport") {
    group = "verification"
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("com.egelon.digitalpet.core.balance.BalanceReportKt")
    systemProperty("content.dir", contentDir.path)
}
