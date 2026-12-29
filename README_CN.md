# ![msnet](docs/assets/banner.png)

[English](README.md) · [Maven Central · 1.0.8](https://central.sonatype.com/artifact/io.github.limuyang2/msnet/1.0.8) · [示例应用](app/src/main/java/io/github/limuyang2/msnet/MainActivity.kt) · [MIT 许可](LICENSE)

**msnet** 是一个 Android HTTP 客户端库。你可以用 Retrofit 风格的注解在 Kotlin 或 Java 接口中声明请求，再通过 Kotlin 协程或 `Call<T>` 调用。[okcronet](https://github.com/limuyang2/okcronet) 通过 [Cronet](https://developer.android.com/develop/connectivity/cronet) 发送请求，服务端支持时可协商使用基于 QUIC 的 HTTP/3。

## 接入

**以下示例要求 Android API 24 或更高版本。** msnet 1.0.8 的 AAR 声明了 `minSdk = 21`，JVM 编译目标为 21。由于 Cronet 500.1.0 要求 API 24，接入它的 App 也需要将 `minSdk` 设为 24 或更高。

在仓库配置中加入 `google()` 和 `mavenCentral()`，然后在 App 模块中添加以下依赖。此方案将 Cronet 原生库打入 APK，无需 Google Play 服务。

```kotlin
dependencies {
    implementation("io.github.limuyang2:msnet:1.0.8")
    implementation("org.chromium.net:cronet:500.1.0")
    implementation("org.chromium.net:cronet-bundled:500.1.0")
}
```

msnet 1.0.8 会传递引入 okcronet 2.1.0。[示例应用](app/build.gradle.kts)直接依赖本地 msnet 模块，使用相同的 Cronet 依赖。

<details>
<summary>通过 Google Play 服务提供 Cronet，减小 APK 体积</summary>

保留 `org.chromium.net:cronet`，将 `cronet-bundled` 换成 `implementation("com.google.android.gms:play-services-cronet:18.1.1")`。创建引擎前，请等待 [CronetProviderInstaller.installProvider(context)](https://developer.android.com/develop/connectivity/cronet/start) 完成，并处理安装失败的情况。

</details>

## 快速开始

### 1. 声明接口

`@Path` 会将参数填入路径中对应的占位符。下面的接口返回 HTTP 状态码、响应头和原始响应体，无需配置转换器就能读取 JSON 文本。

```kotlin
import msnet.Response
import msnet.annotation.GET
import msnet.annotation.Path
import okcronet.http.ResponseBody

interface GitHubApi {
    @GET("repos/{owner}/{repo}")
    suspend fun repository(
        @Path("owner") owner: String,
        @Path("repo") repo: String
    ): Response<ResponseBody>
}
```

### 2. 创建并复用客户端

在应用中调用一次 `createGitHubApi(applicationContext)`，后续请求复用返回的接口实例。`baseUrl` 必须以 `/` 结尾。如果基础地址包含路径前缀，`@GET` 中的相对路径要省略开头的 `/`，才能保留该前缀。

```kotlin
import android.content.Context
import msnet.MSNet
import okcronet.CronetClient
import org.chromium.net.CronetEngine

fun createGitHubApi(context: Context): GitHubApi {
    val engine = CronetEngine.Builder(context.applicationContext)
        .enableQuic(true)
        .build()
    val client = CronetClient.Builder(engine).build()

    return MSNet.Builder()
        .cronet(client)
        .baseUrl("https://api.github.com/")
        .build()
        .create(GitHubApi::class.java)
}
```

### 3. 读取响应

在协程中调用 `printRepository(api)`。即使服务器返回 404，也可以从 `Response` 中读取错误响应体。网络传输失败可能抛出 `IOException`。取消协程时，msnet 会取消正在进行的请求。

```kotlin
suspend fun printRepository(api: GitHubApi) {
    val response = api.repository("limuyang2", "msnet")
    val body = if (response.isSuccessful) response.body() else response.errorBody()

    println("HTTP ${response.code()}")
    body?.use { println(it.string()) }
}
```

## 选择返回类型

| 接口方法 | 行为 |
| --- | --- |
| `suspend fun …: Response<T>` | 通过 `code()`、`isSuccessful`、`body()` 和 `errorBody()` 处理响应，适合需要单独处理 204 或 404 的场景。 |
| `suspend fun …: T` | 直接返回转换后的响应体。状态码为非 2xx 时抛出 `msnet.HttpException`。 |
| `fun …: Call<T>` | 使用 `enqueue(callback)` 异步执行，或在后台线程调用 `execute()` 同步执行。调用 `cancel()` 可取消请求。 |

## 配置单个请求

| 注解 | 作用 |
| --- | --- |
| `@DisableCache` | 跳过本次请求的 HTTP 缓存。 |
| `@PRIORITY` | 设置请求优先级，例如 `UrlRequest.Builder.REQUEST_PRIORITY_HIGHEST`。默认为 `REQUEST_PRIORITY_MEDIUM`。 |
| `@Streaming` | 流式读取成功响应的 `ResponseBody`。默认情况下，msnet 会将响应体完整读入内存。流式读取时请在后台线程处理，并用 `use` 关闭响应体。 |

[完整注解列表](msnet/src/main/java/msnet/annotation)还包括查询参数、请求头、表单和 multipart 上传相关注解。从 1.0.8 起，覆盖 `Content-Type` 时会保留请求体的 `isOneShot()` 标记，避免重复读取一次性上传内容。

## 从 Retrofit 迁移

1. 保留接口路径，将支持的注解从 `retrofit2.http` 改为 `msnet.annotation`。
2. 接口返回类型使用 `msnet.Call` 和 `msnet.Response`。原始请求体和响应体使用 `okcronet.http.RequestBody` 和 `okcronet.http.ResponseBody`。
3. 通过 `MSNet.Builder().cronet(client)` 配置客户端。如果要把 JSON 转成数据类，请用 `addConverterFactory()` 注册 [`msnet.Converter.Factory`](msnet/src/main/java/msnet/Converter.kt)。已有的 Retrofit 转换器和调用适配器需要按 msnet 的接口适配。

AAR 已包含用于保留接口和注解信息的 [R8 规则](msnet/consumer-rules.pro)。接口设计源自 [Retrofit](https://github.com/square/retrofit)。
