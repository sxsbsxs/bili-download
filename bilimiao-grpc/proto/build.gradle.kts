import com.google.protobuf.gradle.*

plugins {
    java
    id("com.google.protobuf")
}

sourceSets {
    main {
        proto.srcDir("src/main/proto")
    }
}

dependencies {
    protobuf("com.google.protobuf:protobuf-java:4.28.0")
}

protobuf {
    protoc {
        artifact = "com.google.protobuf:protoc:4.28.0"
    }
    plugins {
        id("pbandk") {
            artifact = "pro.streem.pbandk:protoc-gen-pbandk-jvm:0.16.0:jvm8@jar"
        }
    }
    generateProtoTasks {
        all().forEach { task ->
            task.builtins {
                remove("java")
            }
            task.plugins {
                id("pbandk") {
                    val generatorJar = project(":bilimiao-grpc:generator")
                        .layout.buildDirectory.file("libs/grpc-generator.jar").get().asFile
                    task.dependsOn(":bilimiao-grpc:generator:jar")
                    option("kotlin_service_gen=${generatorJar.absolutePath}|cn.a10miaomiao.generator.GrpcServiceGenerator")
                }
            }
        }
    }
}
