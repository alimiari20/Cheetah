package model;

import org.junit.jupiter.api.Test;
import java.util.*;
import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;

class MatchRewardsTest {
    final GameEngine engine = new GameEngine(new BoardRepository());
    final PlayerProfile ana = new PlayerProfile(UUID.randomUUID(),"Ana",0,Set.of(),null);
    final PlayerProfile profile = new PlayerProfile(UUID.randomUUID(),"Ben",0,Set.of(ShopItem.HAT),ShopItem.HAT);

    GameSession start(boolean dress) {
        var game = engine.start(Difficulty.MEDIUM,List.of("Ana","Ben"),0,List.of(RED,GREEN));
        if (dress) game.attachProfiles(Map.of(GREEN,profile,RED,ana));
        return game;
    }

    void finish(GameSession game) {
        game.mutableRanking().addAll(List.of(GREEN,RED));
        game.phase(GameSession.Phase.FINISHED);
    }

    void opponent(GameSession game, boolean replaced) {
        var piece = game.findPiece("green-0");
        int at = 4;
        while (!"question".equals(game.board().cell(game.board().path(GREEN).get(at)).symbol())) at++;
        piece.place(game.board(),at);
        engine.beginOpponentEffect(game,piece.id());
        game.recordArrival(piece,at-1);
        var question = new Question("q",engine.questionLandingDifficulty(game,piece.id()),"c","p",
                List.of("a","b","c","d"),0,"r");
        var pending = engine.beginQuestion(game,piece.id(),question);
        if (replaced) game.profileControl(GREEN,AiLevel.EASY);
        game.submitAnswer(pending,0);
        game.profileControl(GREEN,AiLevel.HUMAN);
        var accepted = engine.applyPendingQuestion(game,piece.id(),pending);
        game.notifyObservers(accepted);
        engine.finishOpponentEffect(game);
    }

    @Test void opponentAnswerAndNoChangeToMovement() {
        var plain = start(false);
        var dressed = start(true);
        for (var game : List.of(plain,dressed)) {
            opponent(game,false);
            finish(game);
        }
        assertEquals(plain.events(),dressed.events());
        assertEquals(plain.findPiece("green-0").pathIndex(),dressed.findPiece("green-0").pathIndex());
        assertEquals(plain.ranking(),dressed.ranking());
        assertEquals(Map.of(profile.id(),25L,ana.id(),5L),dressed.rewards().amounts(dressed));
    }

    @Test void replacementAndRematch() {
        var game = start(true);
        opponent(game,true);
        assertTrue(game.rewards().amounts(game).isEmpty());
        finish(game);
        assertEquals(20L,game.rewards().amounts(game).get(profile.id()));
        var again = start(true);
        assertNotEquals(game.rewards().id(),again.rewards().id());
        again.profileControl(GREEN,AiLevel.HARD);
        finish(again);
        again.profileControl(GREEN,AiLevel.HUMAN);
        assertEquals(0L,again.rewards().amounts(again).get(profile.id()));
    }

    @Test void unansweredCancelledAndUnappliedAnswersAreNotPaid() {
        var game=start(true);
        var piece=game.findPiece("green-0");
        int at=4;
        while (!"question".equals(game.board().cell(game.board().path(GREEN).get(at)).symbol())) at++;
        piece.place(game.board(),at);
        engine.beginOpponentEffect(game,piece.id());
        game.recordArrival(piece,at-1);
        var q=new Question("q",Difficulty.EASY,"c","p",List.of("a","b","c","d"),0,"r");
        var pending=game.openQuestion(piece,q);
        game.cancelQuestion(pending);
        assertThrows(IllegalStateException.class,() -> game.submitAnswer(pending,0));
        game.recordArrival(piece,at-1);
        var next=game.openQuestion(piece,q);
        game.submitAnswer(next,0);
        assertThrows(IllegalStateException.class,() -> game.submitAnswer(next,0));
        game.cancelQuestion(next);
        engine.finishOpponentEffect(game);
        game.mutableRanking().addAll(List.of(RED,GREEN));
        game.phase(GameSession.Phase.FINISHED);
        assertEquals(Map.of(profile.id(),5L,ana.id(),20L),game.rewards().amounts(game));
    }

    @Test void actualWinningRollAndRankingUnaffectedOnAllBoards() {
        for (Difficulty difficulty : Difficulty.values()) {
            List<String> plain = null;
            for (var look : new ArrayList<ShopItem>(Arrays.asList(null,ShopItem.CROWN,ShopItem.HAT,
                    ShopItem.CAPE,ShopItem.ARMOUR,ShopItem.EARS,ShopItem.STARS))) {
                var game = engine.start(difficulty,List.of("Ana","Ben"),1,List.of(RED,GREEN));
                if (look!=null) game.attachProfiles(Map.of(GREEN,new PlayerProfile(profile.id(),"Ben",0,Set.of(look),look)));
                var pieces=game.current().pieces();
                int end=game.board().path(GREEN).size()-1;
                pieces.subList(0,3).forEach(piece -> piece.place(game.board(),end));
                pieces.get(3).place(game.board(),end-1);
                engine.roll(game,new Random() {
                    @Override public int nextInt(int bound) { return 0; }
                });
                engine.move(game,pieces.get(3).id());
                if (game.phase()!=GameSession.Phase.FINISHED) engine.completeMove(game);
                assertEquals(GameSession.Phase.FINISHED,game.phase());
                assertEquals(List.of(GREEN,RED),game.ranking());
                if (plain==null) plain=List.copyOf(game.events());
                else assertEquals(plain,game.events());
            }
        }
    }
}
