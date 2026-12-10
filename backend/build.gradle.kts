plugins {
	java
	id("org.springframework.boot") version "4.1.3"
	id("io.spring.dependency-management") version "1.1.7"
	id("org.openapi.generator") version "7.28.0"
	id("com.diffplug.spotless") version "7.0.2"
}

group = "com.naneozim"
version = "0.0.1-SNAPSHOT"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(21)
	}
}

repositories {
	mavenCentral()
}

dependencies {
	implementation("org.springframework.boot:spring-boot-starter-data-jpa")
	implementation("org.springframework.boot:spring-boot-starter-flyway")
	implementation("org.springframework.boot:spring-boot-starter-security")
	implementation("org.springframework.boot:spring-boot-starter-session-jdbc")
	implementation("org.springframework.boot:spring-boot-starter-restclient")
	implementation("org.springframework.boot:spring-boot-starter-validation")
	implementation("org.springframework.boot:spring-boot-starter-webmvc")
	runtimeOnly("org.flywaydb:flyway-database-postgresql")
	runtimeOnly("org.postgresql:postgresql")
	testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
	testImplementation("org.springframework.boot:spring-boot-starter-security-test")
	testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
	testImplementation("org.springframework.boot:spring-boot-testcontainers")
	// 계약 테스트: MockMvc 응답을 openapi.yaml과 대조한다
	testImplementation("com.atlassian.oai:openapi-request-validator-mockmvc:3.0.0")
	testImplementation("org.testcontainers:testcontainers-junit-jupiter")
	testImplementation("org.testcontainers:testcontainers-postgresql")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// openapi.yaml이 계약의 원본이다. 인터페이스와 DTO는 빌드할 때마다 여기서 만든다
val generatedDir = layout.buildDirectory.dir("generated/openapi")

openApiGenerate {
	generatorName.set("spring")
	inputSpec.set("$projectDir/openapi.yaml")
	outputDir.set(generatedDir.get().asFile.path)
	apiPackage.set("com.naneozim.openapi")
	modelPackage.set("com.naneozim.openapi.model")
	configOptions.set(mapOf(
		"useSpringBoot4" to "true",
		"useJackson3" to "true",
		"interfaceOnly" to "true",
		"useTags" to "true",
		"useRecords" to "true",
		"requestMappingMode" to "none",
		"documentationProvider" to "none",
		"annotationLibrary" to "none",
		"openApiNullable" to "false",
		"dateLibrary" to "java8",
	))
}

sourceSets["main"].java.srcDir(generatedDir.map { it.dir("src/main/java") })

tasks.compileJava { dependsOn(tasks.openApiGenerate) }

tasks.withType<Test> {
	useJUnitPlatform()
}

// 포맷은 도구로만 맞춘다(conventions 7장). 생성 코드는 build/ 아래라 대상이 아니다
spotless {
	java {
		target("src/**/*.java")
		googleJavaFormat()
	}
}
