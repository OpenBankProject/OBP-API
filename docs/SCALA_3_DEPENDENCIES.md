# Scala 3 readiness of OBP-API's dependencies

This is step 6 of "Steps that were planned" in [SCALA_3.md](SCALA_3.md). It was written before the move to Scala 3, and the move is now done. SCALA_3.md says what became of each library. It lists every library that OBP-API builds per Scala version, and says what each one needs before a Scala 3 build can use it.

The facts were checked on 7 December 2026 against `develop` at commit `b06ccb225`.

## How each fact was checked

Each fact carries one or more of these marks:

- **[pom]** Read from `pom.xml`, `obp-commons/pom.xml` or `obp-api/pom.xml`, or from `mvn dependency:tree`.
- **[central]** Read from the library's `maven-metadata.xml` on Maven Central (`repo1.maven.org`). "First `_3`" is the oldest version listed there. For a few libraries we also asked for older `_3` versions directly, and none existed.
- **[test]** Seen in a small Scala 3.3.7 program, built and run with `scala-cli`. See "The Scala 3 tests" at the end.
- **[source]** Found by searching the OBP-API source on `develop`.
- **[github]** Read from the library's build file, source or issue tracker on GitHub.

Anything without a mark is a recommendation, not a checked fact.

## How Scala 3 can use a library

A Scala 3 build can use a library in one of two ways:

1. **Its `_3` build.** This is the normal way.
2. **Its `_2.13` build.** Scala 3 can read classes compiled by Scala 2.13. In sbt this is `CrossVersion.for3Use2_13`; in Maven it means keeping the `_2.13` artifact. It fails when our code calls a Scala 2 macro from that library, because Scala 3 cannot run Scala 2 macros. The compiler then reports "Scala 2 macro cannot be used in Dotty" [test].

A macro is code that runs inside the compiler and writes more code. `nameOf(x)`, ScalaTest's `assert` and our own `buildCacheKey` are macros.

## Summary

- **Ready now.** Pekko, Pekko HTTP, http4s, Doobie, elastic4s and scala-xml publish a `_3` build of the exact version we use. Moving them means changing the artifact suffix only [central].
- **Upgrade first, on 2.13.** ScalaTest and Scalactic, json4s, scala-nameof, scalacache and ScalaPB have `_3` builds only in later versions than ours [central]. Each upgrade can be done and tested on 2.13 first.
- **Port or replace.** Our own `scala-macros` has no `_3` build, and only we can make one [github]. `lift-persistence` has a `_3` build only on the hongwei1 fork, not on OpenBankProject/lift-persistence [github]. Twitter's chill has never had a `_3` build [central].
- **Remove.** avro4s and scala-collection-compat are not used by any OBP source file [source]. The Scala compiler and reflection libraries go when runtime reflection and ToolBox go (SCALA_3.md, step 4).

## All direct dependencies

These are the dependencies that OBP-API declares itself [pom]. The libraries they pull in are covered under "Libraries we get through others".

| Library | Version now | Used for | `_3` build of this version? | First `_3` version | Action |
|---|---|---|---|---|---|
| `pekko-actor`, `pekko-remote`, `pekko-slf4j` | 1.1.5 | Actors and remoting | Yes | 1.0.0 | Change the suffix. |
| `pekko-http-core` | 1.1.0 | HTTP client (`AkkaHttpClient.scala`) and HTTP types | Yes | 1.0.0 | Change the suffix. |
| `http4s-ember-server`, `http4s-dsl` | 0.23.37 | The HTTP server and every endpoint | Yes | 0.22.0-M8 | Change the suffix. |
| `doobie-core`, `doobie-hikari` | 1.0.0-RC4 | SQL access | Yes | 0.13.3 | Change the suffix. |
| `elastic4s-client-esjava` (`nl.gn0s1s`) | 8.19.1 | Elasticsearch search | Yes | 8.12.0-RC3 | Change the suffix. |
| `scala-xml` | 2.4.0 | XML in 6 files | Yes | 2.0.0 | Change the suffix. |
| `scalatest`, `scalactic` | 3.0.8 | Tests | No | 3.2.9 | Upgrade to 3.2. See below. |
| `json4s-native` | 3.6.12 | JSON, in 614 files | No | 4.0.2 | Upgrade to 4.1. See below. |
| `scala-nameof` | 2.0.0 | `nameOf(...)` in about 300 files | No | 4.0.0 | Upgrade. See below. |
| `scalacache-redis`, `scalacache-guava` | 0.28.0 | Caching in `Redis.scala` and `InMemory.scala` | No | 1.0.0-M4 (redis); none (guava) | Upgrade or replace. See below. |
| `scalapb-runtime-grpc` | 0.9.0 | gRPC API | No | 0.11.3 | Upgrade and regenerate. See below. |
| `scalameta` | 4.1.12 | Two checks that parse OBP source files | No | 4.12.1 | Keep the 2.13 build, or upgrade. See below. |
| `chill`, `chill-bijection` | 0.9.5 | Kryo encoding of Redis cache entries | No | None | Use the 2.13 build; replace later. See below. |
| `macros` (`OpenBankProject/scala-macros`) | v1.0.0-alpha.4 | `CacheKeyFromArguments.buildCacheKey` in 24 files | No | None | Port. See below. |
| `lift-persistence` (`OpenBankProject/lift-persistence`) | v1.0.5 | Mapper, `Box` and utilities | Only on the hongwei1 fork | v1.0.9 (fork) | See below. Pin the fork's v1.0.10. |
| `avro4s-core` | 4.1.2 | Nothing | No | 5.0.0.M1 | Remove. See below. |
| `scala-collection-compat` | 2.1.2 | Nothing on 2.13 | No | 2.4.4 | Remove. See below. |
| `scala-compiler`, `scala-reflect` | 2.13.18 | ToolBox and runtime reflection | Not applicable | Not applicable | Remove with SCALA_3.md step 4. See below. |
| `scala-library` | 2.13.18 | The standard library | Not applicable | Not applicable | Stays. See below. |

How checked: versions [pom]; `_3` builds and first versions [central]; "Used for" and file counts [source]. "None" means no version has a `_3` build. For our two JitPack libraries this comes from their `build.sbt` [github].

## Notes on each library that needs work

### ScalaTest and Scalactic 3.0.8

SCALA_3.md says ScalaTest already has Scala 3 builds. That is true from 3.2.9, but we use 3.0.8 [pom] [central].

The 3.0.8 build cannot be used from Scala 3. Every `assert` needs an implicit `org.scalactic.source.Position`, and ScalaTest 3.0 makes it with a Scala 2 macro. Under Scala 3 the compiler reports "No given instance of type org.scalactic.source.Position was found" [test].

Action: upgrade to 3.2 on 2.13 first. From ScalaTest 3.1 the test styles live in new packages, for example `org.scalatest.flatspec.AnyFlatSpec`. 112 of our test classes and traits extend `FlatSpec` or `FeatureSpec` [source], so most test files change.

### json4s 3.6.12

OBP-API uses `json4s-native` in 614 files [source]. An earlier proof of concept found that json4s extracts Scala 3 case classes only from 4.1.0-M8. The tests show a more detailed picture [test]:

| json4s build | Fields such as `String`, `Option[String]`, `List[SomeCaseClass]`, `BigDecimal` | Fields such as `Option[Int]`, `List[Long]`, `Map[String, Int]`, `Option[Double]` |
|---|---|---|
| `_2.13` 3.6.12 (ours) | Works | Fails: "Can't find ScalaSig" |
| `_2.13` 4.0.7 and `_3` 4.0.7 | Works | Fails: "Can't find ScalaSig" |
| `_3` 4.1.0-M8 with `scala3-staging` | Works | Works for case classes defined at the top level. Fails for case classes defined inside an `object`: "Bad symbolic reference" |
| `_3` 4.1.0-M8 without `scala3-staging` | Not tested | Fails: `NoClassDefFoundError: scala/quoted/staging/package$` |

The second group fails because Java erases the type inside `Option[Int]` while the program runs. json4s 3 and 4.0 find it again in the Scala 2 signature that the compiler writes into each class. Scala 3 does not write that signature. Version 4.1.0-M8 reads the Scala 3 type information instead, using `scala3-staging`.

Points to weigh:

- 4.1.0-M8 is a milestone. The final releases 4.1.0 and 4.1.1 exist, for `_2.13` and `_3`, but under a new group id, `io.github.json4s` instead of `org.json4s` [central]. The tests above did not cover them. The library check in [SCALA_3.md](SCALA_3.md) covers 4.1.1.
- `scala3-staging` puts the Scala 3 compiler on the runtime classpath [test].
- Some of our case classes are defined inside objects. Before a Scala 3 build, check which of them json4s extracts.

Action: upgrade on 2.13 to `io.github.json4s` 4.1.1 together with SCALA_3.md step 5, which adds tests that compare JSON output byte for byte. Its `_2.13` and `_3` builds exist [central].

### scala-nameof 2.0.0

`nameOf` is a Scala 2 macro, and Scala 3 refuses it [test]. The library has `_3` builds from 4.0.0, and `_2.13` builds up to 6.0.0 [central]. Action: upgrade on 2.13, then change the suffix.

### scalacache 0.28.0

`Redis.scala` and `InMemory.scala` call `memoizeSync` and `memoizeF`, which are Scala 2 macros in 0.28.0 [source]. Scala 3 refuses them [test].

- `scalacache-redis` and `scalacache-core` have `_3` builds only for 1.0.0-M4 to 1.0.0-M6, which are milestones [central].
- `scalacache-guava` stops at 0.28.0 and has no `_3` build [central]. Version 1.0 has modules for Caffeine, Redis and Memcached, but not Guava [github].
- In 1.0 the Scala 3 memoization offers `memoize` and `memoizeF`, but no `memoizeSync` [github].

Action: either move to 1.0 with Caffeine in place of Guava, or replace the two small wrappers with direct cache calls. Only 4 source files import scalacache [source].

### Our scala-macros (CacheKeyFromArguments)

`CacheKeyFromArguments.buildCacheKey` is a Scala 2 macro [github], and 24 files call it [source]. Scala 3 refuses it [test]. The library is built for 2.12 and 2.13 only [github].

Action: write a Scala 3 version in the `scala-macros` repository, using `inline` and quotes. The other choice is to build cache keys by hand at each call.

### ScalaPB 0.9.0

The gRPC classes in `obp-api/src/main/scala/code/obp/grpc` and `com/google/protobuf` were generated by ScalaPB and are kept in the repository (24 files) [source]. The build does not regenerate them [pom].

The runtime has `_3` builds from 0.11.3 [central]. Action: upgrade the runtime and regenerate the classes with a matching ScalaPB generator. This was not tested under Scala 3.

### scalameta 4.1.12

Two checks parse OBP's own source files: `ErrorMessages.getDuplicatedMessageNumbers`, which the `DuplicatedMessages` test runs, and `ApiRole`'s `Util.checkWrongDefinedNames` [source]. Our code only parses source and calls no scalameta macros. The `_2.13` build of 4.1.12 parses source from Scala 3 [test].

Action: none is needed for Scala 3. Upgrading to 4.12.1 or later gives a `_3` build [central]. Moving both checks into test code would also take scalameta out of the server.

### chill 0.9.5

`Redis.scala` encodes cache entries with chill's `KryoInjection` [source]. Kryo is a library that turns objects into bytes.

- chill has no `_3` build in any version [central]. Its last release, v0.10.0, was on 4 June 2021 [github].
- The `_2.13` build of 0.9.5 encodes and decodes a Scala 3 case class from Scala 3 [test]. It needs `--add-opens java.base/java.util=ALL-UNNAMED`, which OBP-API's test configuration already passes [pom].

Action: keep the 2.13 build for a first Scala 3 build, and replace chill in the long run. `io.altoo:scala-kryo-serialization` has `_3` builds [central] and could be evaluated. Any change of encoder changes the bytes stored in Redis, as the comment in `Redis.scala` explains.

### lift-persistence

`lift-persistence` is our own build of Lift's Mapper, database and utility code [github]. It is built for Scala 2.12 and 2.13 only (`crossScalaVersions` in `build.sbt`) [github]. It uses no Scala 2 macros, but it uses `scala-reflect` (`TypeTag`) in 13 files [github].

Scala 3 can use only part of our 2.13 build, as the test shows:

- Scala 3 code can call the library. `Box`, `Full`, `openOr`, `tryo` and `randomString` all work from Scala 3 [test].
- Scala 3 cannot compile a Mapper entity. A five-line entity crashes the Scala 3.3.7 compiler [test]. It reports "An unhandled exception was thrown in the compiler" and an assertion failure on `Mapper[...] & OwnerType`.

The entity in the test is the pattern every OBP entity uses:

```scala
class Thing extends LongKeyedMapper[Thing] with IdPK {
  def getSingleton: KeyedMetaMapper[Long, Thing] = Thing
}
object Thing extends Thing with LongKeyedMetaMapper[Thing]
```

About 160 files in `obp-api/src/main/scala` define Mapper entities [source]. This, not a missing `_3` artifact, is the largest dependency blocker.

The hongwei1 fork of `lift-persistence` has a Scala 3 build, `lift-persistence_3`, published on JitPack from tag v1.0.9 onwards [github]. It comes from pull request hongwei1/lift-persistence#2, merged into the fork on 9 December 2026 and tagged v1.0.10. It is not in OpenBankProject/lift-persistence [github]. The fork's pull request #133 to OBP-API reports that the same entity compiles with it on Scala 3.3.8, 3.7.2 and 3.8.4. That check also saves a row to H2 and reads it back [github].

Ways forward:

1. Use the fork's v1.0.10, which OBP-API pull request #135 does. Publishing the same build from OpenBankProject/lift-persistence would move the pin back to the organisation's repository. This is the smallest step.
2. Move the tables from Mapper to Doobie, so that OBP-API defines no Mapper entities.
3. Report the crash to the Scala 3 compiler team, since a compiler crash is a compiler bug.

`MappedEnumList` asks the caller for an implicit `TypeTag`, which Scala 3 cannot supply [github]. OBP-API does not use it [source].

### avro4s 4.1.2

Only `obp-api/src/main/scala/code/bankconnectors/AvroSerializer.scala` imports avro4s, and no other file refers to `AvroSerializer` [source]. avro4s 4 is built for Scala 2 only, and avro4s 5 for Scala 3 only [central]. avro4s 4 builds its encoders with Magnolia 0.17 and Shapeless 2, which are Scala 2 macro libraries [pom].

Action: delete `AvroSerializer.scala` and the `avro4s-core` dependency. The `org.apache.avro:avro` pin in `obp-api/pom.xml` exists only to fix a security problem in the version avro4s pulls in [pom], so it can go too. No OBP source file imports `org.apache.avro` [source].

### scala-collection-compat 2.1.2

Both `obp-commons/pom.xml` and `obp-api/pom.xml` declare it [pom]. Its comment says it supplied `scala.collection.Factory` on 2.12, which 2.13 has itself. No source file imports `scala.collection.compat` [source], and 2.1.2 has no `_3` build [central].

Action: remove it from both files, and compile to confirm.

### scala-compiler, scala-reflect and scala-library

`scala-compiler` provides ToolBox for `DynamicUtil`, and `scala-reflect` provides runtime reflection. 39 files import `scala.reflect.runtime` [source]. Scala 3 has no replacement for either library, which is why SCALA_3.md lists them as the main obstacles. Remove them as part of SCALA_3.md step 4 and the move away from ToolBox.

`scala-library` stays. Scala 3.3 uses the 2.13 standard library: `scala3-library_3` 3.3.7 depends on `scala-library` 2.13.16 [central]. Scala 3.8 ships its own standard library [github, scala-maven-plugin issue 870].

## Libraries we get through others

`mvn dependency:tree` lists 80 `_2.13` libraries [pom]. Most come with Pekko, http4s, Doobie, Cats Effect and elastic4s, and their `_3` builds bring `_3` versions with them. The ones that need attention go away with the parent library:

- Shapeless 2 and Magnolia 0.17 come only through avro4s.
- `bijection-core` comes only through `chill-bijection`.
- Old `fastparse` and `sourcecode` come through ScalaPB 0.9.0 and scalameta 4.1.12.
- `scalap` comes through scalameta 4.1.12, and `json4s-scalap` through json4s.

`jackson-module-scala` comes through elastic4s and has `_3` builds [central].

## Build plugins and compiler flags

- `scala-maven-plugin` 4.8.1 is in use [pom]. It was tagged on 6 March 2023, about an hour after pull request 674 fixed mixed Java and Scala 3 sources [github]. The issue about Scala 3.8 support (870) was closed on 1 December 2026, so a 3.8 build needs a later plugin [github]. We have not built OBP-API with Scala 3 through this plugin.
- `-Ymacro-annotations` has no Scala 3 equivalent. No OBP source file defines a macro annotation [source]. Remove the flag when the Scala version changes.
- `-Xsource:3` and `-Wconf:cat=scala3-migration:e` are Scala 2 flags for the move itself. They go when the Scala version changes [pom].
- No compiler plugins are declared [pom].

## Suggested order

Each item works on 2.13 and stands on its own:

1. Remove avro4s, the Avro pin and scala-collection-compat.
2. Upgrade scala-nameof.
3. Upgrade ScalaTest and Scalactic to 3.2.
4. Replace or upgrade scalacache, and port `buildCacheKey`.
5. Upgrade ScalaPB and regenerate the gRPC classes.
6. Upgrade json4s together with the JSON comparison tests of SCALA_3.md step 5.
7. Pin the Scala 3 build of `lift-persistence` from the hongwei1 fork (v1.0.10), or decide how OBP-API's tables stop being Mapper entities.

### Progress

OBP-API pull request #135 (hongwei1/OBP-API) carried out all seven items on 2.13. It was merged into the fork's `develop` on 11 December 2026. The tables and notes above describe the versions before it:

- avro4s, its Avro and snappy pins, and scala-collection-compat are removed.
- scala-nameof moves to 6.0.0, and ScalaTest and Scalactic to 3.2.20.
- scalacache and our `scala-macros` are gone. `Redis.scala` and `InMemory.scala` memoize directly, and each call site builds its key with `CacheKey`, in the shape the macro produced.
- ScalaPB moves to 0.11.21, and `scripts/regenerate_grpc.sh` regenerates the gRPC classes.
- `lift-persistence` is pinned to v1.0.10 from the hongwei1 fork. On 12 December 2026 the same Scala 3 build was merged into OpenBankProject/lift-persistence and tagged v1.1.0, and the pin moved there.
- json4s moves to `io.github.json4s` 4.1.1. The contract snapshot tests of SCALA_3.md step 5 show the same responses, byte for byte. In the resource docs, `\uXXXX` escapes now use upper case hex digits, which decode to the same string.
- json4s 4 also reads arrays differently. Looking up a field in an array in which no item has it gives `JNothing`, where 3.6.12 gave an empty array. `JsonUtils.getValueByPath` turns it back into an empty array.

## The Scala 3 tests

Each test is one file, built with `scala-cli` 1.x and Scala 3.3.7 on JDK 25. Each depends on the library exactly as OBP-API does. All of them can be run again in a few minutes.

- **json4s.** Two case classes, `Outer(name, items: List[Inner], ...)` and `Inner(...)`, extracted from a JSON string with `DefaultFormats`. One version used `String`, `Option[String]` and `BigDecimal` fields. A second used `Option[Int]`, `List[Long]`, `Map[String, Int]` and `Option[Double]`, defined both at the top level and inside an `object`.
- **lift-persistence.** The entity shown above, with `lift-persistence_2.13` v1.0.5 from JitPack. A second file calls `Box`, `Full`, `openOr`, `tryo` and `randomString` without defining an entity.
- **scala-nameof, scalacache, scala-macros.** One call each to `nameOf`, `memoizeSync` and `buildCacheKey`, using the `_2.13` builds of our versions.
- **ScalaTest.** One `FunSuite` with one `assert`, using `scalatest_2.13` 3.0.8.
- **chill.** A case class with `List` and `Option[BigDecimal]` fields, encoded and decoded with `KryoInjection` from `chill_2.13` 0.9.5.
- **scalameta.** `"object A { val x = 1 }".parse[Source]` with `scalameta_2.13` 4.1.12.
