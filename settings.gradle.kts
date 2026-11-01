pluginManagement {
    repositories {
        maven("https://maven.aliyun.com/repository/google")
        maven("https://maven.aliyun.com/repository/gradle-plugin")
        maven("https://maven.aliyun.com/repository/central")
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    // 用 PREFER_SETTINGS 而不是 FAIL_ON_PROJECT_REPOS：
    // 本机的 ~/.gradle/init.gradle（国内镜像脚本）会向 project 级注入仓库，
    // FAIL_ON_PROJECT_REPOS 会让所有本地构建直接失败；PREFER_SETTINGS 仍以这里
    // 声明的仓库为准，只是忽略 init 脚本注入的 project 仓库（CI 无 init 脚本，行为不变）
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        maven("https://maven.aliyun.com/repository/google")
        maven("https://maven.aliyun.com/repository/central")
        google()
        mavenCentral()
    }
}
rootProject.name = "df-squad-app"
include(":app")
