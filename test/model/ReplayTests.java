package model;

import java.nio.file.Files;
import java.util.*;

public final class ReplayTests {
    public static void main(String[] args) throws Exception {
        var home = Files.createTempDirectory("cheetah-replay-");
        try {
            var csv = home.resolve("history.csv");
            Files.writeString(csv, HistoryRepository.HEADER + "\n5,easy,01/01/2025;01:02:03,Old,Match,,,00:03:00\n");
            var history = new HistoryRepository(csv);
            var repository = new ReplayRepository(history);
            var old = history.readEntries().get(0);
            check(old.gameId()==5 && repository.load(old).isEmpty(), "Old history remains readable without replay");
            var engine = new GameEngine(new BoardRepository());
            var scene = CaptureScenario.create(engine,Difficulty.HARD,PlayerColor.RED,0,
                    PlayerColor.BLUE,1,CaptureScenario.Direction.East);
            var game = scene.session();
            game.current().pieces().get(2).place(game.board(),0);
            game.current().pieces().get(3).place(game.board(),0);
            var random = new Random() {
                private boolean regular = true;
                @Override public int nextInt(int bound) {
                    if (regular) {
                        regular = false;
                        return 5;
                    }
                    return 1;
                }
            };
            // Arrange the capture for the same legal six that earns the replayed bonus.
            var attackerPath = game.board().path(scene.attacker().color());
            var defenderPath = game.board().path(scene.defender().color());
            int landing = java.util.stream.IntStream.range(6, attackerPath.size() - 8)
                    .filter(i -> defenderPath.contains(attackerPath.get(i))
                            && !game.board().isSafe(attackerPath.get(i)))
                    .findFirst().orElseThrow();
            scene.attacker().place(game.board(), landing - 6);
            scene.defender().place(game.board(), defenderPath.indexOf(attackerPath.get(landing)));
            var recorder = new ReplayRecorder(game,Map.of(PlayerColor.BLUE,AiLevel.HARD));
            try {
                recorder.complete();
                throw new AssertionError("An unfinished game cannot become a replay");
            } catch (IllegalStateException expected) {}
            var roll = engine.roll(game,random);
            recorder.roll(roll);
            var captureBefore = CaptureMove.observe(game, scene.attacker().id());
            engine.move(game, scene.attacker().id());
            var capture = captureBefore.resolved();
            recorder.record(Replay.Kind.MOVE,capture,null,null,0);
            var question = new Question("fixture",Difficulty.MEDIUM,"קטגוריה","שאלה?",
                    List.of("א","ב","ג","ד"),1,"הסבר");
            var before = CaptureMove.observe(game,scene.attacker().id());
            engine.resolveQuestion(game,scene.attacker().id(),question,true);
            recorder.record(Replay.Kind.QUESTION,before.resolved(),new Replay.Answer(question,1,true),null,0);
            SurpriseFixture.apply(engine, game,scene.attacker().id(),SurpriseOutcome.LOSE_NEXT_TURN,random);
            recorder.record(Replay.Kind.SURPRISE,null,null,SurpriseOutcome.LOSE_NEXT_TURN,0);
            engine.completeMove(game);
            recorder.record(Replay.Kind.TURN);
            check(game.phase()==GameSession.Phase.ROLL && game.current().color()==PlayerColor.BLUE,
                    "The next player rolls after the chained surprise");
            recorder.roll(engine.roll(game, new Random() {
                @Override public int nextInt(int bound) { return 0; }
            }));
            engine.pass(game);
            recorder.record(Replay.Kind.PASS);
            check(game.current().color()==PlayerColor.RED, "Red keeps the next regular turn");
            for (var piece : game.current().pieces()) {
                engine.finishPieceDirectly(game,piece);
                recorder.record(Replay.Kind.SURPRISE,null,null,SurpriseOutcome.DIRECT_FINISH,0);
            }
            var replay = recorder.complete();
            var receipt = history.save(game);
            repository.save(receipt,replay);
            var csvBefore = Files.readString(csv);
            var reopened = new HistoryRepository(csv);
            var entries = reopened.readEntries();
            check(entries.get(0).equals(receipt) && entries.get(1).equals(old), "Existing schema and rows persist");
            var reader = new ReplayRepository(reopened);
            check(reader.available(entries).equals(Set.of(receipt.gameId())), "Only completed replay is offered");
            var loaded = reader.load(entries.get(0)).orElseThrow();
            check(loaded.players().equals(replay.players()) && loaded.frames().equals(replay.frames()), "Frames and AI roles round-trip");
            check(new HashSet<>(loaded.board().cells()).equals(new HashSet<>(game.board().cells())), "Exact board round-trips");
            check(loaded.frames().get(0).doubleBlocks().contains(game.board().start(PlayerColor.RED)), "Double Block recorded");
            check(loaded.frames().stream().flatMap(frame -> frame.messages().stream())
                    .anyMatch(message -> message.startsWith("Double Block cleared:")), "Double Block transition recorded");
            check(loaded.frames().get(1).dice().equals(roll), "Regular, special and multiplier retained");
            check(loaded.frames().get(2).motions().stream().anyMatch(Replay.Motion::captured), "Victim recorded");
            check(loaded.frames().get(2).motions().stream().anyMatch(motion -> !motion.captured()
                    && motion.route().equals(capture.route().stream().map(p -> "R"+p.row()+"-C"+p.column()).toList())),
                    "Exact capture route retained");
            check(loaded.frames().get(3).answer().question().equals(question), "Question is reconstructed without the bank");
            check(loaded.frames().get(4).surprise()==SurpriseOutcome.LOSE_NEXT_TURN, "Actual effect recorded");
            check(loaded.frames().get(3).extraRolls()==1 && loaded.frames().get(4).extraRolls()==0
                    && loaded.frames().get(4).messages().contains("Surprise: Attacker loses a pending extra roll!"),
                    "Chained cancellation survives saving and loading");
            check(loaded.project(7).current().color()==PlayerColor.RED, "Replay returns to Red on schedule");
            var end = loaded.project(loaded.frames().size()-1);
            var initial = loaded.project(0);
            check(end.ranking().equals(game.ranking()) && initial.ranking().isEmpty(), "Independent rankings after seeking");
            check(end != game && initial != game && Files.readString(csv).equals(csvBefore), "Seeking cannot write history or change live game");
            var legacyHistory = new HistoryRepository(home.resolve("legacy.csv"));
            var legacyCsv = home.resolve("legacy.csv");
            Files.writeString(legacyCsv, HistoryRepository.HEADER
                    + "\n5,thunder,01/01/2025;01:02:03,Old,Match,,,00:03:00\n");
            var legacyEntry = legacyHistory.readEntries().get(0);
            var legacyFile = Files.createDirectories(legacyHistory.replayDirectory()).resolve("5.replay.gz");
            try (var out = new java.io.DataOutputStream(
                    new java.util.zip.GZIPOutputStream(Files.newOutputStream(legacyFile)))) {
                out.writeUTF("CHEETAH-REPLAY-2");
            }
            var legacyBytes = Files.readAllBytes(legacyFile);
            var legacyCsvBefore = Files.readString(legacyCsv);
            check(new ReplayRepository(legacyHistory).load(legacyEntry).isEmpty(), "Unsupported replay is unavailable");
            check(Arrays.equals(legacyBytes, Files.readAllBytes(legacyFile)), "Unsupported replay is unchanged");
            check(Files.readString(legacyCsv).equals(legacyCsvBefore), "Unsupported replay cannot modify history");
            check(reader.load(receipt).isPresent(), "Official replay remains accessible");
            Files.writeString(csv.resolveSibling("history.csv.replays").resolve(receipt.gameId()+".replay.gz"),"broken");
            check(reader.load(receipt).isEmpty(), "Corrupt sidecar is unavailable");
            check(Files.readString(csv).equals(csvBefore), "Corrupt replay cannot modify history");
            System.out.println("Replay tests passed.");
        } finally {
            try (var paths = Files.walk(home)) {
                for (var path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    private static void check(boolean value,String message) {
        if (!value) throw new AssertionError(message);
    }
}
