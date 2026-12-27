package model;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Compare the entire move trace and an independently calculated payout, not just the winner. */
class ShopSimulationTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());
    private int rolls, answers, captures, surprises, correct, mixed;
    private final Set<PlayerColor> winners = EnumSet.noneOf(PlayerColor.class);

    @Test void pairedGames() {
        int pairs=0;
        for (var board : Difficulty.values()) for (int count=2;count<=4;count++) {
            for (int run=0;run<40;run++) {
                int seed=41000+pairs++;
                var plain=play(board,count,seed,false);
                var dressed=play(board,count,seed,true);
                assertEquals(plain,dressed,"seed "+seed);
            }
        }
        assertEquals(4,winners.size());
        System.out.printf("SHOP pairs=%d completed=%d mixed=%d rolls=%d answers=%d correct=%d captures=%d surprises=%d%n",
                pairs,pairs*2,mixed,rolls,answers,correct,captures,surprises);
    }

    private List<Object> play(Difficulty board,int count,int seed,boolean dress) {
        var dice=new Random(seed);
        var choices=new Random(123456L+seed);
        var colors=new ArrayList<>(Arrays.asList(PlayerColor.values()));
        Collections.rotate(colors,seed%4);
        var names=List.of("A","B","C","D").subList(0,count);
        var game=engine.startNewGame(board,names,seed%count,colors.subList(0,count),dice);
        boolean ai=seed%2==0;
        if (ai) mixed++;
        var seats=new EnumMap<PlayerColor,PlayerProfile>(PlayerColor.class);
        var expected=new HashMap<UUID,Long>();
        for (int i=0;i<count;i++) {
            if (i==count-1 && (ai || seed%3==0)) continue;
            var id=new UUID(seed,i);
            var look=ShopItem.values()[(seed+i)%6];
            seats.put(colors.get(i),new PlayerProfile(id,names.get(i),0,Set.of(look),dress?look:null));
            expected.put(id,0L);
        }
        game.attachProfiles(seats);
        var trace=new ArrayList<Object>();
        for (int step=0;game.phase()!=GameSession.Phase.FINISHED;step++) {
            assertTrue(step<10000,"seed "+seed);
            var color=game.current().color();
            trace.add(color);
            if (game.phase()==GameSession.Phase.ROLL) {
                rolls++;
                engine.roll(game,dice);
                trace.add(game.dice());
            }
            if (game.phase()!=GameSession.Phase.SELECT_PIECE) continue;
            if (game.legalPieceIds().isEmpty()) { engine.pass(game); continue; }
            boolean automated=ai && color==colors.get(count-1);
            var level=AiLevel.values()[1+seed%3];
            var legal=new ArrayList<>(game.legalPieceIds());
            Collections.sort(legal);
            String id=automated ? AiMoveStrategy.forLevel(level).choose(engine,game,choices)
                    : legal.get(choices.nextInt(legal.size()));
            trace.add(id);
            var move=engine.move(game,id);
            trace.add(move);
            captures+=move.captures().size();
            String square=move.squareId();
            for (int chain=0;square!=null && game.phase()!=GameSession.Phase.FINISHED;chain++) {
                assertTrue(chain<500,"chain seed "+seed);
                String symbol=game.board().cell(square).symbol();
                if ("surprise".equals(symbol)) {
                    surprises++;
                    var outcome=SurpriseOutcome.draw(choices);
                    // Opponent selection is exercised separately in MatchRewardsTest and PendingEffectsTest.
                    if (outcome==SurpriseOutcome.OPPONENT_BACKWARD) outcome=SurpriseOutcome.LOSE_NEXT_TURN;
                    var effect=engine.applySurprise(game,id,outcome,dice);
                    trace.add(effect);
                    square=effect.landingSquare();
                } else if ("question".equals(symbol)) {
                    var q=new Question("q",engine.questionLandingDifficulty(game,id),"game","Pick A",
                            List.of("A","B","C","D"),0,"A");
                    int selected=automated ? AiMoveStrategy.answer(level,q.difficulty(),q.text(),q.choices(),choices)
                            : choices.nextInt(2);
                    var pending=engine.beginQuestion(game,id,q);
                    game.submitAnswer(pending,selected);
                    var answer=engine.applyPendingQuestion(game,id,pending);
                    trace.add(answer);
                    answers++;
                    if (selected==0) {
                        correct++;
                        if (seats.containsKey(color)) expected.merge(seats.get(color).id(),5L,Long::sum);
                    }
                    String next=game.findPiece(id).squareId(game.board());
                    if (square.equals(next)) break;
                    square=next;
                } else break;
            }
            engine.completeMove(game);
        }
        assertEquals(count,game.ranking().size());
        var winner=game.ranking().get(0);
        winners.add(winner);
        long win=switch(board) { case EASY -> 10; case MEDIUM -> 20; case HARD -> 40; };
        if (seats.size()>=2) seats.forEach((color,p) -> expected.merge(p.id(),color==winner?win:5L,Long::sum));
        assertEquals(expected,game.rewards().amounts(game),"reward seed "+seed);
        trace.add(game.ranking());
        trace.add(game.events());
        trace.add(expected);
        return trace;
    }
}
