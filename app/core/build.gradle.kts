plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.kotlinx.coroutines.core)
    // Android có sẵn org.xmlpull; trên JVM chỉ cần API để biên dịch.
    compileOnly(libs.xmlpull)

    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.xmlpull)
    testImplementation(libs.kxml2)
}
