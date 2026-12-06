plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(17)
}

tasks.jar {
    archiveBaseName.set("grpc-generator")
}

dependencies {
    compileOnly("pro.streem.pbandk:pbandk-runtime:0.16.0")
    compileOnly("pro.streem.pbandk:protoc-gen-pbandk-lib:0.16.0")
}
