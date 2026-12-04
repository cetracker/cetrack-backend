
import com.bmuschko.gradle.docker.tasks.image.DockerBuildImage
import com.bmuschko.gradle.docker.tasks.image.DockerPushImage
import com.github.spotbugs.snom.Effort
import com.google.devtools.ksp.gradle.KspAATask
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    id("org.springframework.boot") version "4.2.0"
    id("io.spring.dependency-management") version "1.1.7"
    id("com.gorylenko.gradle-git-properties") version "4.0.1"
    id("com.google.devtools.ksp") version "2.3.14" // /for kmapper
    id("org.openapi.generator") version "7.28.0"
    id("com.github.spotbugs") version "6.5.15"
    checkstyle
    idea

    id("com.bmuschko.docker-remote-api") version "10.0.0"

    id("com.ryandens.javaagent-test") version "0.13.0"

    val kotlinVersion = "2.4.21"
    kotlin("jvm") version kotlinVersion
    kotlin("plugin.spring") version kotlinVersion
    kotlin("plugin.jpa") version kotlinVersion
    kotlin("plugin.allopen") version kotlinVersion // https://spring.io/guides/tutorials/spring-boot-kotlin/
    /* lombok https://kotlinlang.org/docs/lombok.html
    kotlin("plugin.lombok") version "1.8.0"
    id("io.freefair.lombok") version "5.3.0"
    */
}

gitProperties {
    keys = listOf("git.branch","git.commit.id","git.commit.time","git.commit.message.short","git.tags","git.commit.user.email")
}

springBoot {
    buildInfo()
}

spotbugs {
    effort = Effort.DEFAULT
    reportsDir = file(layout.buildDirectory.file("reports/spotbugs"))
    excludeFilter = file(layout.projectDirectory.file("config/spotbugs/exclude.xml"))
}

tasks.spotbugsTest {
    reports.create("xml") {
        required.set(true)
        outputLocation.set(layout.buildDirectory.file("reports/spotbugs/test.xml"))
    }
}

tasks.spotbugsMain {
    reports.create("html") {
        required.set(true)
        outputLocation.set(layout.buildDirectory.file("reports/spotbugs/spotbugs.html"))
        setStylesheet("fancy-hist.xsl")
    }
    reports.create("xml") {
        required.set(true)
        outputLocation.set(layout.buildDirectory.file("reports/spotbugs/main.xml"))
    }
}


allOpen {
    // https://spring.io/guides/tutorials/spring-boot-kotlin/
    // Persistence with JPA
    annotation("jakarta.persistence.Entity")
    annotation("jakarta.persistence.Embeddable")
    annotation("jakarta.persistence.MappedSuperclass")
}

/*
kotlinLombok {
    lombokConfigurationFile(file("lombok.config"))
}
*/

group = "de.cyclingsir"
version = "v1.2.0"
java.sourceCompatibility = JavaVersion.VERSION_25

repositories {
    mavenCentral()
//    mavenLocal()
}

// multiple api specs:
// https://stackoverflow.com/a/73081035/2664521
val openapiSpecs = mapOf(
    "bike" to "api/bike-api.yaml",
    "assembly" to "api/assembly-api.yaml",
    "catalog" to "api/catalog-api.yaml",
    "component" to "api/component-api.yaml",
    "maintenance" to "api/maintenance-api.yaml",
    "report" to "api/report-api.yaml",
    "tour" to "api/tour-api.yaml",
    "auth" to "api/auth-api.yaml"
)
// The first spec key "owns" the shared generated files: supporting files (ApiUtil.kt,
// Exceptions.kt, SpringDocConfiguration.kt) and any models that the generator emits for
// multiple specs (e.g. Bike.kt which is referenced via $ref from several specs). For every
// non-owning spec those duplicated files are deleted after generation so the Kotlin compiler
// doesn't see redeclarations.
val openApiOwningSpec = openapiSpecs.keys.first()
val openApiSharedFiles = listOf(
    "src/main/kotlin/de/cyclingsir/cetrack/infrastructure/api/rest/ApiUtil.kt",
    "src/main/kotlin/de/cyclingsir/cetrack/infrastructure/api/rest/Exceptions.kt",
    "src/main/kotlin/org/openapitools/SpringDocConfiguration.kt",
    "src/main/kotlin/de/cyclingsir/cetrack/infrastructure/api/model/Bike.kt",
    "src/main/kotlin/de/cyclingsir/cetrack/infrastructure/api/model/Error.kt",
    "src/main/kotlin/de/cyclingsir/cetrack/infrastructure/api/model/Mounting.kt",
    "src/main/kotlin/de/cyclingsir/cetrack/infrastructure/api/model/MountingChanges.kt",
    "src/main/kotlin/de/cyclingsir/cetrack/infrastructure/api/model/MembershipChange.kt",
    "src/main/kotlin/de/cyclingsir/cetrack/infrastructure/api/model/SlotMapping.kt",
    "src/main/kotlin/de/cyclingsir/cetrack/infrastructure/api/model/RetirementKind.kt",
    "src/main/kotlin/de/cyclingsir/cetrack/infrastructure/api/model/CorrectRetirementRequest.kt",
    // divergent per-spec enum converters; dispensable because enum constant names equal the
    // wire values, so Spring's default String->enum binding covers the query params
    "src/main/kotlin/org/openapitools/configuration/EnumConverterConfiguration.kt"
)
openapiSpecs.forEach {
    println("$rootDir/${it.value}")
    tasks.register("openApiGenerate-${it.key}", org.openapitools.generator.gradle.plugin.tasks.GenerateTask::class) {
        group = "apiGeneration"
        description = "generating files for an api spec"
        generatorName.set("kotlin-spring")
        library.set("spring-boot")
        generateApiTests.set(false)
        generateApiDocumentation.set(false)
        generateModelTests.set(false)
        generateModelDocumentation.set(true)
        inputSpec.set("$rootDir/${it.value}")
        outputDir.set("${layout.buildDirectory.get()}/generated/openapi/${it.key}")
        apiPackage.set("de.cyclingsir.cetrack.infrastructure.api.rest")
        modelPackage.set("de.cyclingsir.cetrack.infrastructure.api.model")
        configOptions.set(
            mapOf(
                "interfaceOnly" to "true",
//            delegatePattern: "true",
                "useSwaggerUI" to "false",
                "useSpringBoot3" to "true",
                // https://github.com/OpenAPITools/openapi-generator/pull/13620 ==> conflicts
                // ==> https://github.com/OpenAPITools/openapi-generator/pull/14369
                // https://github.com/OpenAPITools/openapi-generator/issues/14010
                // https://github.com/OpenAPITools/openapi-generator/issues/13578
                "useBeanValidation" to "true",
                "useTags" to "true",
//            skipDefaultInterface: "true",
//            "hideGenerationTimestamp" to "true"
            )
        )
        typeMappings.set(
            mapOf(
                "integer+int16" to "kotlin.Short"
            )
        )
        // hand-written tri-state model (presence-tracking setters distinguish absent
        // from explicit null - re-open semantics); kotlin-spring can't express this
        schemaMappings.set(
            mapOf(
                "CorrectMountingRequest" to "de.cyclingsir.cetrack.mounting.rest.CorrectMountingRequest",
                "CorrectMembershipRequest" to "de.cyclingsir.cetrack.assembly.rest.CorrectMembershipRequest",
                "CorrectAssemblyMountingRequest" to "de.cyclingsir.cetrack.assembly.rest.CorrectAssemblyMountingRequest"
            )
        )

        if (it.key != openApiOwningSpec) {
            val specKey = it.key
            val outDir = layout.buildDirectory.dir("generated/openapi/$specKey")
            val sharedFiles = openApiSharedFiles
            doLast {
                sharedFiles.forEach { rel ->
                    val f = outDir.get().file(rel).asFile
                    if (f.exists()) f.delete()
                }
            }
        }

//        sourceSets.getByName(SourceSet.MAIN_SOURCE_SET_NAME).java.srcDir("$buildDir/generated/openapi/src")
    }
    tasks.register("openApiValidate-${it.key}", org.openapitools.generator.gradle.plugin.tasks.ValidateTask::class) {
        group = "apiValidation"
        description = "validate the api"
        inputSpec.set("$rootDir/${it.value}")
        inputs.file("$rootDir/${it.value}")
    }
}
tasks.register("openApiGenerateAll") { group = "apiGeneration"; description = "generating all api files"; dependsOn(openapiSpecs.keys.map { "openApiGenerate-$it" }) }
tasks.register("openApiValidateAll") { group = "apiValidation"; description = "validating all api files"; dependsOn(openapiSpecs.keys.map { "openApiValidate-$it" }) }
/* not working yet
openApiValidate {
    inputSpec.set("$rootDir/api/parts-api.yaml")
}
openApiValidate {
    inputSpec.set("$rootDir/api/bike-api.yaml")
}

tasks.withType<org.openapitools.generator.gradle.plugin.tasks.ValidateTask> {
    dependsOn("openApiValidate-part", "openApiValidate-bike")
}
*/


// https://kotlinlang.org/docs/ksp-quickstart.html#make-ide-aware-of-generated-code
// for kMapper and openApiGenerator
kotlin {
    sourceSets.main {
        kotlin.srcDirs(
            "build/generated/ksp/main/kotlin",
            *openapiSpecs.keys.map { "build/generated/openapi/$it/src/main/kotlin" }.toTypedArray()
        )
    }
    sourceSets.test {
        kotlin.srcDir("build/generated/ksp/test/kotlin")
    }
    jvmToolchain(25)
}


val garminFitVersion = "21.222.0"
val kMapperVersion = "1.3.0"
val kotlinLoggingVersion = "8.0.7"
val swaggerVersion = "2.2.56"
val mockKVersion = "1.14.12"
val byeBuddyVersion = "1.18.17"
val derbyVersion = "10.17.1.0"
val commonsCompressVersion = "1.28.0"

configurations.all {
    exclude(group = "org.springframework.boot", module = "spring-boot-starter-logging")
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-log4j2")
    // required for Log4j2 YAML config (log4j2-local.yaml)
    implementation("com.fasterxml.jackson.dataformat:jackson-dataformat-yaml")

    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.flywaydb:flyway-database-postgresql")
    implementation("org.springframework.boot:spring-boot-starter")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")

    // temporarily needed for upload html form - until being replaced by frontend
    implementation("org.springframework.boot:spring-boot-starter-thymeleaf")

    implementation("org.jetbrains.kotlin:kotlin-reflect")
    implementation(kotlin("stdlib-jdk8"))

    implementation("io.github.oshai:kotlin-logging-jvm:$kotlinLoggingVersion")

    implementation("io.swagger.core.v3:swagger-annotations:$swaggerVersion")
    implementation("io.swagger.core.v3:swagger-models:$swaggerVersion")

    // (data) classes mapper - https://github.com/s0nicyouth/kmapper
    implementation("io.github.s0nicyouth:processor_annotations:$kMapperVersion")
    implementation("io.github.s0nicyouth:converters:$kMapperVersion")
    ksp("io.github.s0nicyouth:processor:$kMapperVersion")

    developmentOnly("org.springframework.boot:spring-boot-devtools")
    runtimeOnly("org.postgresql:postgresql")
    runtimeOnly("org.apache.derby:derby:$derbyVersion")
    implementation("org.apache.commons:commons-compress:$commonsCompressVersion")
    // Garmin FIT SDK — license: FIT Protocol License (royalty-free, internal use)
    implementation("com.garmin:fit:$garminFitVersion")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("io.mockk:mockk:$mockKVersion")
    testJavaagent("net.bytebuddy:byte-buddy-agent:$byeBuddyVersion")

    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-postgresql")
}

tasks.withType<KotlinCompile> {
    // Kotlin 2.4 applies param-property by default; see: https://youtrack.jetbrains.com/issue/KT-73255
    kotlin.compilerOptions.freeCompilerArgs = listOf("-Xjsr305=strict")
    dependsOn(openapiSpecs.keys.map { "openApiGenerate-$it" })
}

tasks.withType<KspAATask> {
    dependsOn(openapiSpecs.keys.map { "openApiGenerate-$it" })
}

/*
   id("com.palantir.docker") version "0.34.0" ==> Deprecated!
 - https://bmuschko.github.io/gradle-docker-plugin/current/user-guide/#introduction
 - https://plugins.gradle.org/plugin/org.jetbrains.gradle.docker
 */
tasks.register("docker", DockerBuildImage::class) {
    group = "docker"
    description = "build container image"
    inputDir.set(file("."))
    images.add("ghcr.io/cetracker/cetrack-backend:${version.toString().replace("-SNAPSHOT", "")}")
    images.add("ghcr.io/cetracker/cetrack-backend:latest")
    files(tasks.bootJar.get().archiveFile)
    // https://docs.gradle.org/8.0.1/userguide/validation_problems.html#implicit_dependency
    dependsOn(tasks.getByName(tasks.bootJar.name))
    labels.set(mutableMapOf<String, String>(
        "org.opencontainers.image.source" to "https://github.com/cetracker/cetrack-backend",
        "org.opencontainers.image.description" to "CETracker backend container image",
        "org.opencontainers.image.licenses" to "GPLv3"))
}
tasks.register("dockerPushRelease", DockerPushImage::class) {
    group = "docker"
    description = "push container image"
    images.add("ghcr.io/cetracker/cetrack-backend:${version.toString().replace("-SNAPSHOT", "")}")
    dependsOn(tasks.getByName("docker"))
}
tasks.register("dockerBuildSnapshot", DockerBuildImage::class) {
    group = "docker"
    description = "build container snapshot image"
    inputDir.set(file("."))
    images.add("ghcr.io/cetracker/cetrack-backend:${version.toString()}")
    files(tasks.bootJar.get().archiveFile)
    dependsOn(tasks.getByName(tasks.bootJar.name))
    labels.set(mutableMapOf<String, String>(
        "org.opencontainers.image.source" to "https://github.com/cetracker/cetrack-backend",
        "org.opencontainers.image.description" to "CETracker backend container image SNAPSHOT",
        "org.opencontainers.image.licenses" to "GPLv3"))
}
tasks.register("dockerPushSnapshot", DockerPushImage::class) {
    group = "docker"
    description = "push container snapshot image"
    images.add("ghcr.io/cetracker/cetrack-backend:${version.toString()}")
    dependsOn(tasks.getByName("dockerBuildSnapshot"))
}

tasks.bootRun {
    val properties: java.util.Properties = System.getProperties()
    val mapOfProperties = mutableMapOf<String, Any>()
    properties.forEach { k, v -> mapOfProperties.put(k.toString(), v) }
    systemProperties(mapOfProperties)

    // Support --args='--spring.profiles.active=local,postgres'
    if (System.getProperty("spring.profiles.active") != null) {
        args = listOf("--spring.profiles.active=${System.getProperty("spring.profiles.active")}")
    }
}

tasks.withType<Test> {
    jvmArgs("-Xshare:off", "--sun-misc-unsafe-memory-access=allow")
}

tasks.named<Test>("test") {
    useJUnitPlatform {
        excludeTags("integration")
    }
}

tasks.register<Test>("integrationTest") {
    group = "verification"
    description = "Runs Testcontainers integration tests (requires Docker)"
    useJUnitPlatform {
        includeTags("integration")
        excludeTags("import-integration")
    }
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
}

tasks.register<Test>("importIntegrationTest") {
    group = "verification"
    description = "Runs the MyTourbook import end-to-end integration suite (requires Docker)"
    useJUnitPlatform {
        includeTags("import-integration")
    }
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
}

tasks.getByName<Jar>("jar") {
    enabled = false
}
