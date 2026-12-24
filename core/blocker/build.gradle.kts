plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// The real default lists, when the build provides them (CI does), for RealListsTest.
val filterLists = providers.environmentVariable("EVO_FILTER_LISTS")
tasks.withType<Test>().configureEach {
    filterLists.orNull?.let {
        inputs.dir(it).withPathSensitivity(PathSensitivity.RELATIVE)
        environment("EVO_FILTER_LISTS", it)
    }
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:privacy"))
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
}
