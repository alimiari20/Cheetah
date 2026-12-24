# Reproducing the release checks

Use a graphical macOS session and a clean checkout. The probes here are independent utilities outside the Maven source roots. Keep them off the application classpath in normal use. Use a fresh OS account for preference isolation and copies of synthetic profiles for every probe. Do not point them at a live player profile.

## Regression and coverage

This run used JDK 23.0.2 targeting release 17, Maven 3.9.12, Surefire 3.5.2, Ant 1.10.12 and JaCoCo 0.8.13. Set AGENT and CLI to the absolute paths of the JaCoCo runtime agent and standalone CLI JARs. The small foreground agent asks macOS to activate each opened frame. The two focus-sensitive suites need an active application. The agent has no references to the game or tests.

```sh
ant prepare-question-ai
ant -Dbuild.dir=target/rc -Ddist.dir=target/distribution assemble-jar
ant -Dbuild.dir=target/standalone test-all
mvn test-compile
mkdir -p target/probes
javac --release 17 -d target/probes docs/ludo13/verification/Focus.java
echo 'Premain-Class: Focus' >target/probes/manifest
jar cfm target/focus.jar target/probes/manifest -C target/probes Focus.class
RUN=$(mktemp -d)
mvn -DforkCount=3 "-DargLine=-javaagent:$PWD/target/focus.jar -javaagent:$AGENT=destfile=$RUN/release.exec,includes=model.*:view.*:controller.*:database.*:security.*:storage.*:com.cheetahludo.*" surefire:test
java -jar "$CLI" report "$RUN/release.exec" --classfiles target/classes --sourcefiles src --csv "$RUN/classes.csv" --html "$RUN/html" --xml "$RUN/report.xml"
```

Start with a fresh execution file. Report XML counters at the root for overall coverage. Inner class line ranges can overlap, so adding every class line count in the CSV gives a different denominator. Only the Jupiter processes were instrumented. The standalone Ant tools are outside the JUnit count.

## Recovery and performance

```sh
mkdir -p target/probes
javac --release 17 -cp dist/CheetahLudo.jar -d target/probes docs/ludo13/verification/*Probe.java
CP=dist/CheetahLudo.jar:target/probes
java -cp "$CP" ProfileProbe
java -cp "$CP" ReplayProbe "$COPY_OF_SYNTHETIC_PROFILE"
java -cp "$CP" RestartProbe "$COPY_OF_WALKTHROUGH_PROFILE"
```

ProfileProbe creates its own temporary database. A child JVM halts with code 77 inside an uncommitted revision update. The parent checks exact recovery and times 100 saves and reads. ReplayProbe needs a copy of a synthetic profile containing a completed match. Use the same recording on both builds, printed frame count and checksum included. RestartProbe needs a recording with controller replacement, a question, an answer, a special choice, an AI turn and victory. It replays prefixes into fresh databases, then opens them in a second JVM. A match can satisfy more than one condition on the same frame. Both probes use a profile directory containing cheetah.db, not the path of the file itself.

A clean profile timing sample on macOS uses `/usr/bin/time -l java -Duser.home="$(mktemp -d)" -jar dist/CheetahLudo.jar --check`. Compare medians of three alternating runs of each build with the same runtime and machine. The diagnostic measures startup through resource validation, excluding Swing interaction.

The separate base-schema check uses package access to reconstruct the older empty schema in a new temporary directory. Compile `Legacy.java` with the same classpath and output directory and run `database.Legacy`. It creates one synthetic regular ranking and a language preference, verifies two opens and checks rejection of a future mode version.
