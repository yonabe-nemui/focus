plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.ktor)
    alias(libs.plugins.kotlinSerialization)
    application
}

group = "app.focus.personal"
version = "1.0.0"
application {
    mainClass.set("app.focus.personal.ApplicationKt")

    val isDevelopment: Boolean = project.ext.has("development")
    applicationDefaultJvmArgs = listOf("-Dio.ktor.development=$isDevelopment")
}

// ローカル開発では API キーなしで起動する(本番は FOCUS_API_KEY 未設定だと起動しない)
tasks.named<JavaExec>("run") {
    environment("FOCUS_ALLOW_NO_API_KEY", "true")
}

// Dockerfile が参照するため、fat JAR の名前をバージョン付きにせず固定する
ktor {
    fatJar {
        archiveFileName.set("server-all.jar")
    }
}

dependencies {
    implementation(projects.shared)
    implementation(libs.logback)
    implementation(libs.ktor.serverCore)
    implementation(libs.ktor.serverNetty)
    implementation(libs.ktor.serverContentNegotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    testImplementation(libs.ktor.serverTestHost)
    testImplementation(libs.kotlin.testJunit)
}
