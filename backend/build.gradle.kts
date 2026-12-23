plugins {
	java
	id("org.springframework.boot") version "4.1.3"
	id("io.spring.dependency-management") version "1.1.7"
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
	implementation("org.springframework.boot:spring-boot-starter-actuator")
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

// CI가 테스트를 나눠 돌릴 때 쓴다(#644). TEST_SHARD=1/3이면 셋 중 첫 몫만, 없으면 전체를 돌린다.
// 파일 순서대로 번갈아 나누므로 새 테스트도 저절로 한 몫에 들어간다. 목록에 없는 클래스는 첫 몫이 맡는다
val testShard = providers.environmentVariable("TEST_SHARD").orNull?.let { value ->
	val parts = value.split("/").map { it.toIntOrNull() ?: 0 }
	require(parts.size == 2 && parts[0] in 1..parts[1]) { "TEST_SHARD는 1/3처럼 쓴다: $value" }
	parts[0] - 1 to parts[1]
}

tasks.withType<Test> {
	useJUnitPlatform()
	testShard?.let { (shard, total) ->
		val root = file("src/test/java")
		val shardOf = fileTree(root) { include("**/*Test.java", "**/*Tests.java") }.files
			.map { it.relativeTo(root).invariantSeparatorsPath.removeSuffix(".java") }
			.sorted()
			.withIndex()
			.associate { (index, name) -> name to index % total }
		exclude { element ->
			!element.isDirectory &&
				(shardOf[element.path.removeSuffix(".class").substringBefore("$")] ?: 0) != shard
		}
	}
	// 테스트가 직접 읽는 src 밖의 파일. 등록하지 않으면 이 파일만 고쳤을 때 테스트를 건너뛴다(#508)
	inputs.files(
		"openapi.yaml",
		fileTree("ops"),
		fileTree("seed") { include("*.json") },
		"../docs/plan/ai-destinations.md",
		"../infra/reapply-withdrawals.sql",
	).withPropertyName("filesReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
}

// 테스트 소스에 main이 여럿이라(DistributionSamples 등) 띄울 클래스를 직접 정한다(#675)
tasks.named<org.springframework.boot.gradle.tasks.run.BootRun>("bootTestRun") {
	mainClass = "com.naneozim.TestNaneozimApplication"
}

// 포맷은 도구로만 맞춘다(conventions 7장)
spotless {
	java {
		target("src/**/*.java")
		googleJavaFormat()
	}
}
