# ![msnet](docs/assets/banner.png)

[简体中文](README_CN.md) · [Maven Central · 1.0.8](https://central.sonatype.com/artifact/io.github.limuyang2/msnet/1.0.8) · [Demo](app/src/main/java/io/github/limuyang2/msnet/MainActivity.kt) · [MIT](LICENSE)

**msnet** turns Kotlin and Java interfaces into HTTP clients for Android. Declare endpoints with Retrofit-style annotations and call them with Kotlin coroutines or `Call<T>`. [okcronet](https://github.com/limuyang2/okcronet) runs the requests through [Cronet](https://developer.android.com/develop/connectivity/cronet), which can negotiate HTTP/3 over QUIC with supported servers.

## Installation

**The examples require Android API 24 or later.** The msnet 1.0.8 AAR declares `minSdk = 21` and targets JVM 21. Cronet 500.1.0 raises the app's minimum to API 24.

Add `google()` and `mavenCentral()` to your repositories. The following app dependencies bundle Cronet with your APK and work without Google Play services.

```kotlin
dependencies {
    implementation("io.github.limuyang2:msnet:1.0.8")
    implementation("org.chromium.net:cronet:500.1.0")
    implementation("org.chromium.net:cronet-bundled:500.1.0")
}
```

msnet 1.0.8 includes okcronet 2.1.0 as a transitive dependency. The [demo app](app/build.gradle.kts) uses the local msnet module with the same bundled Cronet dependencies.

<details>
<summary>Use Google Play services to keep the native library out of your APK</summary>

Keep `org.chromium.net:cronet` and replace the `cronet-bundled` dependency with `implementation("com.google.android.gms:play-services-cronet:18.1.1")`. Before creating the engine, wait for [CronetProviderInstaller.installProvider(context)](https://developer.android.com/develop/connectivity/cronet/start) to finish and handle installation failures.

</details>

## Quick start

### 1. Declare an endpoint

Each `@Path` parameter fills a placeholder in the URL. This example returns the HTTP status, headers and raw response body, so you can read the JSON without a converter.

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

### 2. Create the client once

Call `createGitHubApi(applicationContext)` once and reuse the returned service. The base URL must end in `/`. Use a relative path in `@GET` to retain any path prefix from the base URL.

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

### 3. Read the response

Call `printRepository(api)` from a coroutine. A 404 returns a normal `Response` with an error body. Transport failures can throw `IOException`. Cancelling the coroutine cancels the in-flight call.

```kotlin
suspend fun printRepository(api: GitHubApi) {
    val response = api.repository("limuyang2", "msnet")
    val body = if (response.isSuccessful) response.body() else response.errorBody()

    println("HTTP ${response.code()}")
    body?.use { println(it.string()) }
}
```

## Choose a return type

| Service method | Behavior |
| --- | --- |
| `suspend fun …: Response<T>` | Inspect `code()`, `isSuccessful`, `body()` or `errorBody()`. Useful when 204 or 404 is expected. |
| `suspend fun …: T` | Return the decoded body directly. A non-2xx response throws `msnet.HttpException`. |
| `fun …: Call<T>` | Use `enqueue(callback)` or call `execute()` off the main thread. Cancel with `cancel()`. |

## Configure individual requests

| Annotation | Effect |
| --- | --- |
| `@DisableCache` | Bypass the HTTP cache for this request. |
| `@PRIORITY` | Set a priority such as `UrlRequest.Builder.REQUEST_PRIORITY_HIGHEST`. The default is `REQUEST_PRIORITY_MEDIUM`. |
| `@Streaming` | Read a successful `ResponseBody` as a stream. By default, msnet buffers it in memory. Read off the main thread and close the body with `use`. |

The [annotations](msnet/src/main/java/msnet/annotation) also cover query parameters, headers, form fields and multipart uploads. In 1.0.8, overriding `Content-Type` preserves the upload body's `isOneShot()` flag.

## Migrating from Retrofit

1. Keep your endpoint paths and switch supported annotations from `retrofit2.http` to `msnet.annotation`.
2. Use `msnet.Call` and `msnet.Response` for service methods, and `okcronet.http.RequestBody` and `okcronet.http.ResponseBody` for raw bodies.
3. Build the service with `MSNet.Builder().cronet(client)`. For JSON models, register a [`msnet.Converter.Factory`](msnet/src/main/java/msnet/Converter.kt) with `addConverterFactory()`. Retrofit converters and call adapters need to be adapted to msnet's interfaces.

The AAR includes [R8 consumer rules](msnet/consumer-rules.pro) for annotated interfaces. See [Retrofit](https://github.com/square/retrofit) for the original interface design.
