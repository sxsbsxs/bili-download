plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(17)
    sourceSets {
        main {
            kotlin.srcDir("src/commonMain/kotlin")
            kotlin.srcDir(project(":bilimiao-grpc:proto").layout.buildDirectory.dir("generated/source/proto/main/pbandk"))
        }
    }
}

dependencies {
    api("pro.streem.pbandk:pbandk-runtime:0.16.0")
}

tasks.named("compileKotlin") {
    dependsOn(":bilimiao-grpc:proto:generateProto")
}
