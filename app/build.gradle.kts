plugins {
    java
    jacoco
    id("org.springframework.boot") version "3.5.14"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "com.sequel.demo"
version = "0.1.0-SNAPSHOT"

val mortarVersion = "0.1.0-alpha.1"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

dependencies {
    implementation(project(":payments"))
    implementation("io.github.sequelcore:mortar-spring-boot-starter:$mortarVersion")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-web")

    compileOnly("io.github.sequelcore:mortar-processor:$mortarVersion")
    annotationProcessor("io.github.sequelcore:mortar-processor:$mortarVersion")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation("io.github.sequelcore:mortar-testkit:$mortarVersion")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    // Exercise a consuming product's JPA transaction with the JDBC monetary adapter.
    testImplementation("org.springframework:spring-orm")
    testImplementation("org.hibernate.orm:hibernate-core")
    testImplementation("org.testcontainers:junit-jupiter")
    testImplementation("org.testcontainers:postgresql")
    testImplementation("org.postgresql:postgresql")
    testImplementation("com.stripe:stripe-java:34.0.0")
    // Stripe model annotations must be present at compile time under -Werror.
    testImplementation("com.google.code.gson:gson")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(
        listOf(
            "-Xlint:all",
            "-Werror",
            "-parameters",
            "-Xlint:-processing"
        )
    )
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

tasks.named("check") {
    dependsOn("jacocoTestCoverageVerification")
}

tasks.named<JacocoCoverageVerification>("jacocoTestCoverageVerification") {
    classDirectories.setFrom(
        files(
            classDirectories.files.map { classesDir ->
                fileTree(classesDir) {
                    exclude("**/Q*.class")
                    exclude("**/Q*$*.class")
                    exclude("**/SequelBackendDemoApplication.class")
                }
            }
        )
    )
    violationRules {
        rule {
            limit {
                minimum = "0.80".toBigDecimal()
            }
        }
    }
}
