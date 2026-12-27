# NewPipe Extractor Android API 26 Compatibility Patch

- **Upstream Project:** `TeamNewPipe/NewPipeExtractor` (<https://github.com/TeamNewPipe/NewPipeExtractor>)
- **Upstream Base Tag:** `v0.27.2` (released `2026-12-19`)
- **Patched Pinned Artifact:** `com.github.TeamNewPipe:NewPipeExtractor:v0.27.2-sonora.1`
- **License:** GNU General Public License v3.0 or later (see `LICENSE` in this directory and `META-INF/LICENSE` inside the JAR; original copyright and license notices are preserved verbatim).

## Upstream `v0.27.2` Changes vs `v0.27.1`

- Initial Kotlin migration (`#1576`, `#1601`, `#1583`) — 92 classes (`Info`, `InfoItem`, `InfoItemsCollector`, `Collector`, `InfoItemExtractor`, `ServiceList`, and `timeago/*`) compiled with Kotlin `2.5.0` (`@kotlin.Metadata mv=[2,5,0]`).
- `[Bandcamp]` Throw exception if URL cannot be extracted in `BandcampPlaylistInfoItemFeaturedExtractor` (`#1583`).
- `[Bandcamp]` Set `cart_client_id` cookie in `BandcampFeaturedExtractor` (`#1594`).
- `[YouTube]` Fix parsing Shorts view count in channels (`#1595`).
- `[PeerTube]` Do not accept OneDrive share URLs (`#1574`).
- Dependency bumps: `protobuf-javalite` `4.36.2` → `4.37.0` (`#1599`), `org.jetbrains.kotlin.jvm` `2.4.21` → `2.5.0` (`#1592`).

## Patches Applied Locally

### 1. Android API 26–32 `URLEncoder`/`URLDecoder` Compatibility

`org.schabi.newpipe.extractor.utils.Utils` in upstream `v0.27.2` still calls:
- `URLEncoder.encode(string, StandardCharsets.UTF_8)`
- `URLDecoder.decode(url, StandardCharsets.UTF_8)`

Both `(String, Charset)` overloads were introduced in Java 10 and added to Android only in **API 33 (Android 13)**. Core library desugaring (`desugar_jdk_libs:2.1.5`) does not rewrite them, causing a fatal `NoSuchMethodError` on Android 8.0–12 (API 26–32).

Replaced only `org/schabi/newpipe/extractor/utils/Utils.class` in the `v0.27.2` JAR using `patch/src/main/java/org/schabi/newpipe/extractor/utils/Utils.java` compiled with `javac --release 17`, using the API 1–36+ charset-name overloads:
- `URLEncoder.encode(string, StandardCharsets.UTF_8.name())`
- `URLDecoder.decode(url, StandardCharsets.UTF_8.name())`

Bytecode verification confirmed 442/442 classes at Java 17 major version 61 and zero remaining `(Ljava/lang/String;Ljava/nio/charset/Charset;)Ljava/lang/String;` references to `URLEncoder`/`URLDecoder`.

### 2. Kotlin `2.2.10` Toolchain & Stdlib Alignment

Upstream `v0.27.2`'s POM declares `org.jetbrains.kotlin:kotlin-stdlib:2.5.0` and compiles 92 classes with `@kotlin.Metadata(mv=[2,5,0])` (`Info`, `InfoItem`, `ServiceList`, `Collector`, `InfoItemExtractor`, `InfoItemsCollector`, and `timeago/*`). Bytecode inspection confirmed the JAR only references long-standing Kotlin stdlib APIs (`Intrinsics`, `CollectionsKt`, `MapsKt`, `TuplesKt`, `EnumEntriesKt`, `DefaultConstructorMarker`, annotations). The local POM omits the `kotlin-stdlib:2.5.0` transitive edge, and `app/build.gradle.kts` enables `-Xskip-metadata-version-check` so the project stays cleanly pinned to AGP `9.1.1` and Kotlin `2.2.10`.
