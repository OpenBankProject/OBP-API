# OBP-API and Scala 3

This doc records the move of OBP-API to Scala 3: what stood in the way, what was done about each obstacle, and what is left.

It began as a plan on Dec 5, 2026 (S.R.), written when no move was decided. It was updated on Dec 9, 2026, after the work on the `build/scala-3-migration` branch (PR #2899) finished. The background sections keep their reasoning, and each says how its question was settled.

## Where things stand (December 2026)

On the `build/scala-3-migration` branch, obp-api and obp-commons are both compiled by Scala 3.3.8. The branch is waiting to be merged.

- **No Scala 2.13 library is left.** Every dependency is its Scala 3 build (`_3`). The Maven enforcer bans any `_2.13` artifact, and it bans `scala-reflect`, so neither can come back through a new dependency. `scala-library` has no suffix and is not affected: Scala 3 runs on the 2.13 standard library.
- **Libraries that were replaced.**
  - `lift-persistence` is the `lift-persistence_3` build of OpenBankProject/lift-persistence (v1.1.0).
  - `elastic4s` is the `_3` build (8.19.1).
  - `chill`, the Kryo serializer for Pekko, is replaced by `scala-kryo-serialization_3` (Kryo 5).
  - `scalameta` is removed. It had been used only by two lint checks, and even its newest Scala 3 build depends on modules (`common2`, `io`, `trees2`) that are published only for 2.13. The checks now read the source text with regular expressions: the role-name check in `ApiRole.scala` and the duplicate-message-number check in `ErrorMessages.scala` (asserted by `DuplicatedMessages`).
- **Lift Mapper.** No table uses Mapper any more. Every table is read and written through Doobie, and Liquibase creates the schema. obp-api has no `net.liftweb.mapper` import. It uses `lift-persistence_3` only for `Box` and a few utilities (`net.liftweb.common`, `util` and `db`).
- **ToolBox.** Scala code held in a string is compiled by the Scala 3 compiler (`DotcScalaCompiler`). This covers Dynamic Endpoints, the dynamic methods of the Internal Connector and ABAC rules written in Scala.
- **Runtime reflection.** `scala-reflect` is gone. It is the Scala 2 library, and cannot read the type information Scala 3 writes into class files (TASTy). Values and members are read with Java reflection (`JavaReflectUtils`). Declared types are read from TASTy: `ScalaSource` gives the members and constructor of a class as its source writes them, and `TypeShape` takes from it a type argument that Java erases, such as the `Int` of `Option[Int]`. `docs/scala3-reflection-triage.md` lists what Java reflection alone cannot tell.
- **JSON stays the same.** Snapshot tests compare endpoint responses with stored JSON (`obp-api/src/test/resources/api-contract`). The Resource Docs and Message Docs of every version were also compared byte for byte with their output before obp-commons moved to Scala 3.

## Steps taken

1. **Scala 2.13.** OBP-API moved from Scala 2.12 to 2.13 in August 2026. Scala 3 can use most libraries built for 2.13, so this was the first requirement. "Library check (December 2026)" below lists the exceptions we found.
2. **Our own Lift persistence library.** OBP-API no longer depends on the Lift framework. It uses `lift-persistence`, our own build of Lift's Mapper, database and utility code. OBP-API pins v1.1.0 from OpenBankProject/lift-persistence, which is published for Scala 2.13 and for Scala 3 (`lift-persistence_3`). The old Lift web framework (`lift-webkit`) is no longer on the classpath.
3. **http4s for all endpoints.** Every API version is now served by http4s, and no OBP source file uses Lift's web code (PR #2828).
4. **CEL for ABAC rules.** ABAC rules can be written in CEL instead of Scala (`rule_language` is `scala` or `cel`, with CEL the default in API Manager). This removes one of the reasons OBP-API compiles Scala code while it runs. See "CEL for ABAC rules" below.
5. **Doobie and Liquibase instead of Mapper.** All tables moved off Lift Mapper. See "Lift Mapper and Scala 3" below.
6. **Runtime reflection removed.** Swagger, OpenAPI and message docs, the connectors, the JSON serializers and the converters use Java reflection and explicit lists. The signatures of the Connector methods that dynamic code can implement are the same as before, except for 39 that scala-reflect had read wrongly from the Scala 3 class, such as `Object` in place of `Boolean`.
7. **The Scala 3 build.** obp-api and obp-commons compile with Scala 3.3.8, with the dependencies above.

## What stood in the way

OBP-API used two Scala 2 features that Scala 3 does not have, and one library that needed porting.

1. **Runtime reflection** (`scala.reflect.runtime`, `TypeTag`, `typeOf`): about 20 files looked inside case classes while the server runs, to find field names, field types and whether a field is an `Option` or a list. The main users were Swagger and OpenAPI generation (`SwaggerJSONFactory`, `JsonSchemaGenerator`), the connector code (`ConnectorEndpoints`, `bankconnectors/package.scala`, the connector generator), `CustomJsonFormats` and `ReflectionUtils`.
2. **ToolBox** (`scala.tools.reflect.ToolBox` in `DynamicUtil.scala`): compiles Scala code held in a string while the server runs. It was used by Dynamic Endpoints, the dynamic methods of the Internal Connector and ABAC rules written in Scala (`AbacRuleEngine` compiles each one).
3. **Lift Mapper**, the database layer (see "Lift Mapper and Scala 3" below).
4. **json4s**, the JSON library. Its 2.13 build cannot read `Option` of a number or a Boolean into a Scala 3 case class. Its Scala 3 build can, but it runs the Scala 3 compiler inside the server. See "Library check (December 2026)" below.

`DynamicUtil` can also run JavaScript (GraalVM Polyglot) and Java (a Java script engine) as well as Scala.

## Why Scala 3 dropped reflection and ToolBox

Scala 2 reflection is not a separate library. It is a slice of the Scala 2 compiler's own internals, made public. That had three costs:

- The compiler could not be changed without breaking everyone's reflection code, and Scala 3 is a new compiler.
- It was slow, large and for a long time not safe to use from several threads at once.
- Macros were built on it, so they stayed "experimental" for ten years.

Scala 3 moves the work to compile time instead. The compiler writes full type information into the class files (TASTy). Code can read a case class's fields while compiling (`scala.deriving.Mirror`, `inline`, quotes), which is faster and checked by the compiler. Compiling new code while the program runs is still possible, but only by bringing the Scala 3 compiler into the application on purpose.

## What was chosen

**For reflection (schemas, connectors, JSON):** Java reflection for names and values, and TASTy for the declared types that Java erases. This changes no code that works and no output. Compile-time derivation (`Mirror`, Magnolia) would have meant rewriting every schema and JSON format, and the Resource Docs and Message Docs had to stay byte for byte the same. Building schemas from the example JSON of each Resource Doc was also possible, but it would have changed the output.

**For user code compiled at runtime (Dynamic Endpoints, Internal Connector, ABAC):** the Scala 3 compiler is embedded (`DotcScalaCompiler`), so Scala stays the language of existing stored code. It is heavy and slow to start, and its API is not promised to stay stable. JavaScript (GraalVM) is still available, and for ABAC there is CEL. Running user-supplied Scala inside the server is hard to sandbox, and `DynamicUtil` keeps an allowed-methods list to limit it, so moving stored code to JavaScript or CEL would still lower a security risk.

## CEL for ABAC rules

CEL (Common Expression Language) is a small open-source language from Google for deciding yes or no from some data. Kubernetes, Google Cloud access conditions and Envoy use it for the same kind of job as OBP's ABAC rules. A rule looks like this:

```
has(account) && account.bank_id == bank.id && user.entitlements.exists(e, e.role == "CanSeeTransactions")
```

Why it suits ABAC:

- **It always finishes.** There are no loops, only built-in list checks (`exists`, `all`, `filter`, `map`), so a rule cannot hang the server.
- **It has no side effects.** A rule cannot reach files, the network or the database, so it is sandboxed by the language itself.
- **Rules are checked when saved.** OBP declares the variables a rule may use and their types, and a rule with a mistake is refused at save time, not on a live request.
- **It is fast.** A rule is compiled once and each check takes microseconds.
- **It can be analysed.** The parsed rule is a tree, so checks such as "this rule is always true" become reliable instead of pattern matching on text.
- **It runs in many places.** There are implementations for Java (`dev.cel`, maintained by Google), Go (the reference one), C++, JavaScript and Rust, so other OBP components could check the same rule.

What has been built (merged into `develop`):

1. A documented view of the data a rule can see (`user`, `bank`, `account`, `transaction`, `customer`, their attributes and entitlements), instead of passing internal Scala objects.
2. Money: CEL has whole numbers and floating-point numbers but no decimal type. Amounts are numbers with up to 15 significant digits, which compare exactly with a literal such as `10000`. Rules should compare amounts, not add them up.
3. Any error while checking a rule (for example a missing field) counts as "deny".
4. Each rule records its language, `scala` or `cel`. CEL is the default for new rules in API Manager.

Still to do:

1. Add OBP functions where they make rules clearer, for example `user.hasRole("CanSeeTransactions")`.
2. Offer a way to rewrite existing Scala rules in CEL, and keep the Scala engine only until they have moved.

## Lift Mapper and Scala 3

Lift Mapper was OBP-API's database layer: about 140 entities, and about 300 source files that imported `net.liftweb.mapper`. It worked well, and the problem was never what it can do. The problem was that upstream Lift is rarely released, and that the Scala 3 compiler crashes on Mapper's entity pattern (`object X extends class X`), so a Scala 3 build could not hold Mapper entities at all. `docs/scala3-lift-mapper-blocker.md` has the analysis and the routes that were weighed.

The route taken was to remove Mapper, not to work around it:

- Every table is read and written through Doobie.
- Liquibase creates the schema from one changelog, for every supported database.
- What is left of Lift is `lift-persistence_3`, our own Scala 3 build, which supplies `Box` and a few utilities. obp-api has no `net.liftweb.mapper` import.

The Scala 3 flip was sequenced after this work, because removing Mapper deleted the blocker instead of containing it.

## Library check (December 2026)

This is step 1 of "Steps that were planned" below. It was run on `develop`, which was still Scala 2.13, before that branch moved. Where it says what OBP-API uses, it means `develop` at that time. The `scala3-compat-check/` project tries the libraries OBP-API uses from Scala 3. It uses the versions in OBP-API's pom on `develop` as of 12 December 2026. Earlier versions were tried too, and the notes below say where they differ. Its README says how to run it. Each check was also compiled with Scala 2.13, where all of them pass. So a failure under Scala 3 is not a mistake in the check.

Compilers tried: Scala 3.3.8 (the long-term support release), 3.7.2 and 3.8.4, on JDK 25 with Maven 3.9.16 and scala-maven-plugin 4.9.5. All three gave the same result in every check.

| Library | Version tried | Result under Scala 3 | Way round it |
|---|---|---|---|
| `lift-persistence` (Mapper) | `lift-persistence_2.13` v1.1.0 | An entity does not compile | Use `lift-persistence_3` v1.1.0 |
| json4s | `json4s-native_2.13` 4.1.1 | Works, except `Option` of a number or a Boolean | Use `json4s-native_3` 4.1.1 with `scala3-staging` |
| OBP macros module | `macros_2.13` v1.0.0-alpha.4 | Refused at compile time | Not needed: OBP-API no longer uses it |

There is no lift-json to test any more. OBP-API moved to json4s, and `lift-persistence` no longer contains `net.liftweb.json`.

### Mapper

OBP-API defines an entity as a class and a meta object of the same name: `class Pet extends LongKeyedMapper[Pet] with IdPK` and `object Pet extends Pet with LongKeyedMetaMapper[Pet]`. With the 2.13 build of v1.1.0, Scala 3 refuses the entity class:

```
Member method equals of mixin trait KeyedMapper is missing a concrete super implementation in class Pet.
```

With v1.0.5, which OBP-API used before, the same code crashes the compiler while it checks types:

```
assertion failure for net.liftweb.mapper.Mapper[...] & OwnerType <:< net.liftweb.mapper.Mapper[...], frozen = true
...
java.lang.AssertionError: assertion failed
  at dotty.tools.dotc.core.Types$LazyRef.ref(Types.scala:3165)
  at dotty.tools.dotc.core.TypeComparer.glbArgs(TypeComparer.scala:2413)
```

Each version gives the same output on 3.3.8, 3.7.2 and 3.8.4. The crash confirms what the `build/scala-3-migration` branch found earlier. Scala 3 cannot use the 2.13 build of the keyed Mapper classes (`KeyedMapper`, `KeyedMetaMapper`) to define an entity. A newer compiler does not help.

There is a way round it. Version v1.1.0 also has a Scala 3 build, `lift-persistence_3`. It comes from pull request OpenBankProject/lift-persistence#3 and is published on JitPack. With it, the same entity compiles on all three compilers. The check then creates the table in H2, saves a row and reads it back. The main change is in `FieldFinder`, which finds an entity's mapped fields by their declared type instead of calling them.

So Mapper does not rule out Scala 3. OBP-API already uses v1.1.0 for Scala 2.13, so a Scala 3 build would take `lift-persistence_3` of the same version. The check covers one small entity. It has not compiled OBP-API's own entities.

### json4s

The 2.13 build of json4s parses JSON and writes case classes back to JSON. It can also extract JSON into Scala 3 case classes with strings, numbers, `BigDecimal`, nested case classes, lists, `Option[String]` and default values.

It cannot extract a field whose type is `Option` of a number or a Boolean, such as `Option[Int]`, `Option[Long]`, `Option[Double]` or `Option[Boolean]`. For those, json4s reads the type from information that only the Scala 2 compiler writes into class files. With a Scala 3 case class it fails:

```
org.json4s.package$MappingException: Can't find ScalaSig for class check.POptInt
```

The whole extraction fails, not just that field. OBP-API's main sources mention these types about 380 times in 126 files, although not all of them are in JSON case classes.

json4s 3.6.12, which OBP-API used before, and the Scala 3 build of 4.0.7 fail in the same way.

The Scala 3 build of 4.1.1 does extract them, including into case classes defined inside an object. It needs `scala3-staging` added as a dependency. That library runs the Scala 3 compiler while the program runs. Without it, the extraction fails with `NoClassDefFoundError: scala/quoted/staging/package$`.

### Macros module

Until December 2026, OBP-API called `CacheKeyFromArguments.buildCacheKey` from the macros module 26 times in 16 files. It is a Scala 2 macro, and Scala 3 cannot run Scala 2 macros. Compiling a call to it fails on all three compilers:

```
Scala 2 macro cannot be used in Dotty. See https://docs.scala-lang.org/scala3/reference/dropped-features/macros.html
```

There is no Scala 3 version of the module. OBP-API no longer needs one: pull request hongwei1/OBP-API#135 removed the macro. An ordinary function, `CacheKey(...)`, now builds the same keys, and it does not depend on the Scala version.

### One build detail

From Scala 3.8, the standard library is published as `scala-library` 3.8 instead of reusing the 2.13 one. A Maven build that also has 2.13 libraries can pick `scala-library` 2.13 and then fail while running with `NoClassDefFoundError: scala/deriving/Mirror$Product`. The check project sets the version of `scala-library` itself to avoid this.
## Steps that were planned

The first plan listed these steps, from cheapest to most expensive. Each had to work on Scala 2.13 and change nothing for users. This is how each one ended.

1. **Test the libraries under Scala 3.** Done. It showed that Mapper was a blocker, which led to its removal.
2. **Turn on Scala 3 warnings** with `-Xsource:3` on 2.13. Not needed. The code moved to Scala 3 directly.
3. **Count stored Scala code.** Still open. Find out how many deployments store Scala code in Dynamic Endpoints, Internal Connector methods and ABAC rules. If few do, offer JavaScript and CEL as the replacements and drop the embedded Scala 3 compiler.
4. **Remove runtime reflection.** Done (see "Steps taken").
5. **Check JSON stays the same.** Done. Tests compare each endpoint's response byte for byte with the current one. STABLE versions must not change, and these tests prove they have not.
6. **Keep dependencies on Scala 3-ready versions.** Done for the move, and now enforced: a `_2.13` dependency fails the build. When a library is upgraded, check that it has a `_3` build, and replace any that never will.

Not in scope: changing any API behaviour, renaming endpoints or rewriting working code just for Scala 3 style.
