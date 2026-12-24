plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

/* What the app takes from the site: its tokens, its words, its mixing rules,
   its drawings and its catalogue, read from the site's own sources by
   tools/sync.mjs into build/web before anything compiles.

   The site is a checkout of journal-mahiro-uk on this machine: the folder
   -Psite=<dir> or OYAMA_SITE names, else the one beside this repository. */
val repo: File = listOfNotNull(providers.gradleProperty("site").orNull, System.getenv("OYAMA_SITE"))
    .map { rootDir.resolve(it) }
    .plus(rootDir.resolve("../journal-mahiro-uk"))
    .map { it.canonicalFile }
    .let { tried -> tried.firstOrNull { it.resolve("src/styles/oyama-tokens.css").isFile } ?: tried.first() }
val web = layout.buildDirectory.dir("web")

fun nodePath(): String {
    val home = System.getProperty("user.home")
    val onPath = (System.getenv("PATH") ?: "").split(File.pathSeparator).map { File(it, "node") }
    val usual = listOf("/opt/homebrew/bin/node", "/usr/local/bin/node", "$home/.volta/bin/node", "$home/.local/share/mise/shims/node").map(::File)
    return (onPath + usual).firstOrNull { it.canExecute() }?.absolutePath ?: "node"
}

val syncWeb = tasks.register<Exec>("syncWeb") {
    description = "Reads the site's design tokens, words, rules, drawings and catalogue into build/web."
    inputs.file(rootDir.resolve("tools/sync.mjs"))
    inputs.file(repo.resolve("src/styles/oyama-tokens.css"))
    inputs.file(repo.resolve("src/lib/care.ts"))
    inputs.file(repo.resolve("src/components/CareNote.tsx"))
    inputs.file(repo.resolve("public/app-icon-512-maskable.png"))
    inputs.files(repo.resolve("public/essay-rain.jpg"), repo.resolve("public/essay-autumn.jpg"))
    inputs.files(
        fileTree(repo.resolve("src/lib")) { include("mix.ts", "traits.ts", "mechanisms.ts", "journal.ts", "spring.ts", "molsvg.ts", "cnControlled.ts", "zh-*.ts") },
        repo.resolve("src/components/Doodle.tsx"),
        repo.resolve("src/components/icons/glyphs.ts"),
    )
    inputs.dir(repo.resolve("public/data"))
    outputs.dir(web)
    workingDir = rootDir
    commandLine(nodePath(), "tools/sync.mjs", web.get().asFile.absolutePath, repo.absolutePath)
    doFirst {
        if (!repo.resolve("src/styles/oyama-tokens.css").isFile) throw GradleException(
            "The site's sources weren't found at $repo. Clone https://github.com/SmirnovaOyama/journal-mahiro-uk beside this repository, or pass -Psite=<dir>.",
        )
    }
}

/* A release is signed with a key that is not in this repository: the keystore
   file and its passwords are named by the environment (.github/workflows/build.yml
   takes them from the repository's secrets). Without them a release is left unsigned. */
val signingStore: File? = System.getenv("SIGNING_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.isFile }

android {
    namespace = "uk.mahiro.journal"
    compileSdk = 36

    defaultConfig {
        applicationId = "uk.mahiro.journal"
        minSdk = 26
        targetSdk = 36
        // Each build by the workflow counts one up, so a later one installs over an earlier.
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionName = System.getenv("VERSION_NAME")?.takeIf { it.isNotBlank() } ?: "1.1.2"
    }

    signingConfigs {
        if (signingStore != null) create("release") {
            storeFile = signingStore
            storePassword = System.getenv("SIGNING_STORE_PASSWORD")
            keyAlias = System.getenv("SIGNING_KEY_ALIAS")
            keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
        }
    }

    buildTypes {
        debug {
            // A second copy beside the installed one, with data of its own: ./gradlew :app:installDebug -Pbeside
            if (project.hasProperty("beside")) applicationIdSuffix = ".beside"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets["main"].assets.srcDir(web.get().asFile.resolve("assets"))
    sourceSets["main"].kotlin.srcDir(web.get().asFile.resolve("kotlin"))
    sourceSets["main"].res.srcDir(web.get().asFile.resolve("res"))

    testOptions {
        unitTests.all {
            // The tests read the site's words and catalogue out of build/web, so a change there runs them again.
            it.inputs.files(syncWeb).withPropertyName("web").withPathSensitivity(PathSensitivity.RELATIVE)
            it.systemProperty("web", web.get().asFile.absolutePath)
            it.systemProperty("expected", providers.gradleProperty("expected").orNull ?: "")
            it.maxHeapSize = "2g"
            // A failure is told in full, so the workflow's log says which line or which pair it was.
            it.testLogging.setExceptionFormat("full")
        }
    }
}

tasks.named("preBuild") { dependsOn(syncWeb) }

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.material3)
    implementation(libs.navigation3.runtime)
    implementation(libs.navigation3.ui)
    implementation(libs.activity.compose)
    implementation(libs.serialization.json)
    implementation(libs.glance.appwidget)
    testImplementation(libs.junit)
}
