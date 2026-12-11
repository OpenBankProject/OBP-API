# OBP-API and Scala 3

This doc has some notes and queries about Scala 3.

Take some of it with a pinch of salt but probably the direction is a gradual one as per Next Small Steps below.

S.R. Dec 5, 2026

## Status (December 2026)

There is no decision to move OBP-API to Scala 3, and no date. The approach is to take small steps that are worth doing anyway, on Scala 2.13, so that a move becomes cheaper whenever it happens. Each step must stand on its own: if we never move to Scala 3, the step should still have been worth it.

Steps already taken:

1. **Scala 2.13.** OBP-API moved from Scala 2.12 to 2.13 in August 2026. Scala 3 can use most libraries built for 2.13, so this was the first requirement. "Library check (December 2026)" below lists the exceptions we found.
2. **Our own Lift persistence library.** OBP-API no longer depends on the Lift framework. It uses `lift-persistence`, our own build of Lift's Mapper, database and utility code. OBP-API pins v1.0.10 from hongwei1/lift-persistence, which is published for Scala 2.13 and for Scala 3 (`lift-persistence_3`). The old Lift web framework (`lift-webkit`) is no longer on the classpath.
3. **http4s for all endpoints.** Every API version is now served by http4s, and no OBP source file uses Lift's web code (PR #2828).
4. **CEL for ABAC rules.** ABAC rules can be written in CEL instead of Scala (`rule_language` is `scala` or `cel`, with CEL the default in API Manager). This removes one of the reasons OBP-API compiles Scala code while it runs. See "CEL for ABAC rules" below.

The rest of this document explains what still stands in the way, and the next small steps.

## What still stands in the way

OBP-API uses two Scala 2 features that Scala 3 does not have. Two of its libraries also work only with their own Scala 3 builds.

1. **Runtime reflection** (`scala.reflect.runtime`, `TypeTag`, `typeOf`): mostly removed in December 2026. Swagger and OpenAPI generation, the connectors and the JSON code no longer use it. 10 files still import it, but only two of them use it while the server runs. `InternalConnector` lists the connector's methods with it, and `DynamicUtil` needs it for ToolBox. The rest are deprecated methods and code generators for developers. The new code has one limit under Scala 3. It reads types such as the `Int` of `Option[Int]` from the Scala 2 signature in the class file, which Scala 3 does not write. Step 4 of "Next small steps" gives the details.
2. **ToolBox** (`scala.tools.reflect.ToolBox` in `DynamicUtil.scala`): compiles Scala code held in a string while the server runs. It is used by Dynamic Endpoints, the dynamic methods of the Internal Connector and ABAC rules written in Scala (`AbacRuleEngine` compiles each one).
3. **Lift Mapper**, the database layer (see "Lift Mapper and Scala 3" below).
4. **json4s**, the JSON library. Its 2.13 build cannot read `Option` of a number or a Boolean into a Scala 3 case class. Its Scala 3 build can, but it runs the Scala 3 compiler inside the server. See "Library check (December 2026)" below.

`DynamicUtil` can already run JavaScript (GraalVM Polyglot) and Java (a Java script engine) as well as Scala.

## Why Scala 3 dropped reflection and ToolBox

Scala 2 reflection is not a separate library. It is a slice of the Scala 2 compiler's own internals, made public. That had three costs:

- The compiler could not be changed without breaking everyone's reflection code, and Scala 3 is a new compiler.
- It was slow, large and for a long time not safe to use from several threads at once.
- Macros were built on it, so they stayed "experimental" for ten years.

Scala 3 moves the work to compile time instead. The compiler writes full type information into the class files (TASTy). Code can read a case class's fields while compiling (`scala.deriving.Mirror`, `inline`, quotes), which is faster and checked by the compiler. Compiling new code while the program runs is still possible, but only by bringing the Scala 3 compiler into the application on purpose.

## Alternatives for OBP-API

**For reflection (schemas, connectors, JSON):**

1. **Compile-time derivation:** use `Mirror`, or a library built on it such as Magnolia, to generate schemas and JSON formats while compiling. Errors show up at build time, not on a request.
2. **Build schemas from the example JSON in each Resource Doc**, which already exists for every endpoint. This needs no reflection at all and works in Scala 2 and 3.
3. **Java reflection.** It loses generic types such as `Option[Int]` because of erasure, so they must come from somewhere else.

OBP-API now uses option 3, with the Scala 2 signature filling in the lost types. A Scala 3 build needs another source for them, such as option 1 or the TASTy information.

**For user code compiled at runtime (Dynamic Endpoints, Internal Connector, ABAC):**

1. **Embed the Scala 3 compiler.** This keeps Scala as the user language, but it is heavy, slow to start and its API is not promised to stay stable.
2. **Move to JavaScript (GraalVM)**, which `DynamicUtil` already supports. It is sandboxed by design and well maintained.
3. **For ABAC, use an expression language.** This is now done with CEL (see below).

Options 2 and 3 also reduce a security risk: running user-supplied Scala inside the server is hard to sandbox, and `DynamicUtil` needs an allowed-methods list to limit it.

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

Lift Mapper is OBP-API's database layer: about 140 entities in `ToSchemify`, and about 300 source files import `net.liftweb.mapper`. It works well, and the problem was never what it can do. The problem was that upstream Lift is rarely released. We have dealt with that by building it ourselves (`lift-persistence`), so we now control its releases and its Scala versions.

For Scala 3 this means:

- **Scala 3 cannot use our 2.13 build to define entities.** This has now been tested: see "Library check (December 2026)" below.
- **So porting it is our job, and a port now exists.** Because we own the build, nobody else will port Mapper to Scala 3. Mapper relies heavily on implicits and on its `MappedField` machinery, so the port was real work. The `lift-persistence` version OBP-API uses now has a Scala 3 build, described below. That build does not depend on `scala-reflect`. The 2.13 build still does.

OBP-API also uses Doobie, in about 30 files, alongside Mapper rather than instead of it. Every table is still defined as a Mapper entity. Doobie is used where a single SQL statement does the job better: complex or slow reads, updates that must be atomic (a status change guarded by the current status, or a row lock), and batch inserts of metrics.

This document makes no recommendation about Mapper's future. The Scala 3 question for Mapper was only whether Scala 3 can use our build, or what it would take to port it. The library check below answers it.

## Library check (December 2026)

This is step 1 of "Next small steps" below. The `scala3-compat-check/` project tries the libraries OBP-API uses from Scala 3. It uses the versions in OBP-API's pom on `develop` as of 12 December 2026. Earlier versions were tried too, and the notes below say where they differ. Its README says how to run it. Each check was also compiled with Scala 2.13, where all of them pass. So a failure under Scala 3 is not a mistake in the check.

Compilers tried: Scala 3.3.8 (the long-term support release), 3.7.2 and 3.8.4, on JDK 25 with Maven 3.9.16 and scala-maven-plugin 4.9.5. All three gave the same result in every check.

| Library | Version tried | Result under Scala 3 | Way round it |
|---|---|---|---|
| `lift-persistence` (Mapper) | `lift-persistence_2.13` v1.0.10 | An entity does not compile | Use `lift-persistence_3` v1.0.10 |
| json4s | `json4s-native_2.13` 4.1.1 | Works, except `Option` of a number or a Boolean | Use `json4s-native_3` 4.1.1 with `scala3-staging` |
| OBP macros module | `macros_2.13` v1.0.0-alpha.4 | Refused at compile time | Not needed: OBP-API no longer uses it |

There is no lift-json to test any more. OBP-API moved to json4s, and `lift-persistence` no longer contains `net.liftweb.json`.

### Mapper

OBP-API defines an entity as a class and a meta object of the same name: `class Pet extends LongKeyedMapper[Pet] with IdPK` and `object Pet extends Pet with LongKeyedMetaMapper[Pet]`. With the 2.13 build of v1.0.10, Scala 3 refuses the entity class:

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

There is a way round it. Version v1.0.10 also has a Scala 3 build, `lift-persistence_3`. It comes from the hongwei1 fork (pull request hongwei1/lift-persistence#2) and is published on JitPack. With it, the same entity compiles on all three compilers. The check then creates the table in H2, saves a row and reads it back. This build is not in OpenBankProject/lift-persistence. The pull request's notes describe the three Scala 3 source files it adds. The main change is in `FieldFinder`, which finds an entity's mapped fields by their declared type instead of calling them.

So Mapper does not rule out Scala 3. OBP-API already uses v1.0.10 for Scala 2.13, so a Scala 3 build would take `lift-persistence_3` of the same version. The check covers one small entity. It has not compiled OBP-API's own entities.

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

## Next small steps

Each step works on Scala 2.13 and changes nothing for users. They are listed roughly from cheapest to most expensive.

1. **Test the libraries under Scala 3.** Done in December 2026; see "Library check (December 2026)" above. Mapper and json4s work under Scala 3 with their Scala 3 builds, but not fully with their 2.13 builds. OBP-API no longer uses the macros module.
2. **Turn on Scala 3 warnings.** Done. The build passes `-Xsource:3` on 2.13, which warns about code that will break or behave differently under Scala 3. It also passes `-Wconf:cat=scala3-migration:e`, which makes those warnings errors, so new code cannot add them.
3. **Count stored Scala code.** Find out how many deployments store Scala code in Dynamic Endpoints, Internal Connector methods and ABAC rules. If few do, offer JavaScript and CEL as the replacements.
4. **Remove runtime reflection.** Done for the code that runs while the server answers requests. Swagger, OpenAPI and message docs, the connectors, the JSON serializers and the converters now use Java reflection and explicit lists. Their output is byte for byte the same as before.
   - Field types come from `TypeShape`, which reads the Java generic signature. Java shows only `Object` for a type argument such as the `Int` of `Option[Int]`. That type is read from the class's Scala 2 signature.
   - A class compiled by Scala 3 has no Scala 2 signature. There the type is taken from the example value, which fails for a `None` or an empty list. A Scala 3 build needs a reader for the TASTy signature in its place.
   - Still on scala-reflect: the deprecated `ReflectUtils` methods and the `JsonUtils.getType` and `OBPEnumeration` methods that take a scala-reflect `Type`. The code generators used only by developers are too: `CodeGenerateUtils`, `ConnectorBuilderUtil`, `CommonsCaseClassGenerator` and `AdapterStubBuilder`. So are `DynamicUtil` and `InternalConnector.methodNameToSymbols`, which belong to step 3.
5. **Check JSON stays the same.** Before changing JSON libraries, add tests that compare each endpoint's response byte for byte with the current one. STABLE versions must not change, and these tests prove they have not.
6. **Keep dependencies on Scala 3-ready versions.** Pekko, http4s, Cats Effect, Doobie and ScalaTest already have Scala 3 builds. Check each remaining library when it is upgraded, and replace any that will never have one. [SCALA_3_DEPENDENCIES.md](SCALA_3_DEPENDENCIES.md) lists every Scala library we use, whether it has a Scala 3 build, and what to do about it.

Only after steps 1 to 4 would it make sense to try a Scala 3 build on a branch and decide whether to switch.

Not in scope: changing any API behaviour, renaming endpoints or rewriting working code just for Scala 3 style.
