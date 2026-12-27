package model;

import database.DatabaseManager;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static model.PlayerColor.*;

class ShopHistoryTest {
    @TempDir Path dir;

    @Test void rejectAnotherPlayersIdBeforeSaving() throws Exception {
        DatabaseManager.start(dir);
        var file=dir.resolve("history.csv");
        var history=new HistoryRepository(file);
        var other=history.shop().create("Other");
        var game=new GameEngine(new BoardRepository()).start(Difficulty.EASY,List.of("Ana","Ben"),0,List.of(RED,GREEN));
        game.attachProfiles(Map.of(RED,new PlayerProfile(other.id(),"Ana",0,Set.of(),null)));
        game.mutableRanking().addAll(List.of(RED,GREEN));
        game.phase(GameSession.Phase.FINISHED);
        assertThrows(IOException.class,() -> history.save(game));
        assertEquals(0,history.shop().profiles().get(0).paws());
        assertTrue(history.readEntries().isEmpty());
    }

    @Test void crashOnEitherSideOfFileReplacementAndRepeatedSave() throws Exception {
        DatabaseManager.start(dir);
        Path file = dir.resolve("history.csv");
        var history = new HistoryRepository(file);
        var profile = history.shop().create("Ben");
        var other = history.shop().create("Zoe");
        var game = new GameEngine(new BoardRepository()).start(Difficulty.EASY,
                List.of("Zoe","Ben"),0,List.of(RED,GREEN));
        game.attachProfiles(Map.of(GREEN,profile,RED,other));
        assertThrows(IllegalStateException.class, () -> history.save(game));
        assertEquals(0,history.shop().profiles().get(0).paws());
        game.mutableRanking().addAll(List.of(GREEN,RED));
        game.phase(GameSession.Phase.FINISHED);

        var before = new HistoryRepository(file,(from,to) -> { throw new IOException("before"); });
        assertThrows(IOException.class, () -> before.save(game));
        DatabaseManager.start(dir);
        history.reconcile();
        assertEquals(0,history.shop().profiles().get(0).paws());

        var after = new HistoryRepository(file,(from,to) -> {
            Files.move(from,to,StandardCopyOption.REPLACE_EXISTING);
            throw new IOException("after");
        });
        assertThrows(IOException.class, () -> after.save(game));
        DatabaseManager.start(dir);
        history.reconcile();
        assertEquals(10,history.shop().profiles().get(0).paws());
        assertEquals(history.save(game),history.save(game));
        history.reconcile();
        assertEquals(10,history.shop().profiles().get(0).paws());
        assertEquals(2,Files.readAllLines(file).size());
        assertEquals(1,history.shop().profiles().get(0).wins());
        assertEquals(0,history.shop().profiles().get(1).wins());
        assertEquals(5,history.shop().profiles().get(1).paws());
    }
}
