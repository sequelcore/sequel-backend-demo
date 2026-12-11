plugins {
    `java-library`
    jacoco
}

group = "com.sequel"
version = "0.1.0-SNAPSHOT"

java { toolchain { languageVersion.set(JavaLanguageVersion.of(21)) } }

dependencies {
    implementation(platform("org.springframework.boot:spring-boot-dependencies:3.5.14"))
    api("com.stripe:stripe-java:34.0.0")
    implementation("com.google.code.gson:gson")
    testImplementation(platform("org.springframework.boot:spring-boot-dependencies:3.5.14"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror", "-parameters"))
}
tasks.withType<Test>().configureEach { useJUnitPlatform() }

tasks.named("check") { dependsOn("jacocoTestCoverageVerification") }
tasks.named<JacocoCoverageVerification>("jacocoTestCoverageVerification") {
    dependsOn("test", ":app:test")
    executionData(tasks.named<Test>("test").get(), project(":app").tasks.named<Test>("test").get())
    violationRules { rule { limit { minimum = "0.80".toBigDecimal() } } }
}
