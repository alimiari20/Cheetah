# Validation report

The Eclipse Java edition was compiled with Java 21 using `javac --release 17`.

Commands:

```
ant clean test
ant jar
java -jar dist/CheetahLudo.jar
```

`test/model/EngineTests.java` runs without external libraries. Tests exercise board data, question cycling, dice modes, legal moves, sixes and rerolls, double blocks, capturing, safe stars, finish rules, quiz movement, surprises, skips, history CSV, and headless board graphics.

The GUI's primary window was also opened on an X virtual display and captured for visual inspection; game controls, board, player cards, and match activity panels were visible. User-platform runtime, all question/chain dialogs, and long full-match flows should still be manually checked in Eclipse.

For Windows x64 R8, use the packaged Temurin 21 launcher for desktop gameplay and offline Admin analysis. ONNX Runtime 1.22.0 failed to initialize with the Microsoft C++ runtime 14.36.32532.0 shipped with the local Oracle JDK 21.0.5. In the same isolated Oracle runtime, switching only the app-local C++ runtime DLLs to 14.40.33810.0 made the semantic analysis test pass. R8 uses the existing Temurin 21.0.7 runtime, which already carries the newer DLLs. The ZIP does not require an installed JDK.

Use `Run-CheetahLudo.bat --check` after extracting the full archive. The check loads the boards and bundled questions. Starting a match and running a difficulty suggestion in Question Management also exercises the Swing and native analysis paths.
