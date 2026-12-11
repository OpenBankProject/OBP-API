# Scala 3 library check

This small Maven project checks whether Scala 3 can use the libraries OBP-API depends on, as they are published for Scala 2.13. It is not part of the OBP-API build. The results are in `docs/SCALA_3.md`, under "Library check (December 2026)".

There are four checks, each in its own source folder, so that a compiler crash in one does not hide the others:

- `src/mapper`: defines a Lift Mapper entity the way OBP-API does. It creates the table in an H2 database in memory, saves a row and reads it back.
- `src/json`: parses JSON with json4s, extracts it into a case class with the field types OBP-API uses, and writes it back.
- `src/jsonprobe`: extracts one field type at a time, to show which types fail.
- `src/macros`: calls `CacheKeyFromArguments.buildCacheKey` from OBP's macros module, as OBP-API did until December 2026.

## Running it

You need JDK 25 and Maven.

```sh
export JAVA_HOME=$(/usr/libexec/java_home -v 25)
cd scala3-compat-check

# Scala 3.3.8 (the default), one check at a time
mvn -B -Dcheck=mapper clean compile exec:java
mvn -B -Dcheck=json clean compile exec:java
mvn -B -Dcheck=jsonprobe clean compile exec:java
mvn -B -Dcheck=macros clean compile exec:java

# The same source compiled with Scala 2.13, to show the check itself is correct
mvn -B -Pscala213 -Dcheck=mapper clean compile exec:java
```

The `mapper`, `json` and `macros` checks print `OK` lines when they work, and a failure ends the build with an error. The `jsonprobe` check prints one line for each field type, with the value or the error, and does not fail the build. A compiler crash ends any check with an error.

## Options

- Another Scala 3 compiler: `-Dscala3.version=3.7.2`. From Scala 3.8 the standard library is published as `scala-library` 3.8, so also pass `-Dscala3.stdlib.version=3.8.4` with `-Dscala3.version=3.8.4`.
- The Scala 3 build of `lift-persistence`: `-Dlift.binary=3`.
- The `lift-persistence` OBP-API used before December 2026: `-Dlift.group=com.github.OpenBankProject.lift-persistence -Dlift.version=v1.0.5`.
- The Scala 3 build of json4s: `-Djson4s.binary=3`, with `-Pscala3,json4s-staging` to add the `scala3-staging` library it needs.
- The json4s OBP-API used before December 2026: `-Djson4s.group=org.json4s -Djson4s.version=3.6.12`.
