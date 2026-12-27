package model;

import java.util.*;

/** One regular match. The observer only stages an answer. The engine confirms it after resolution. */
public final class MatchRewards implements GameObserver {
    private final UUID match = UUID.randomUUID();
    private final Map<PlayerColor,PlayerProfile> seats;
    private final Set<PlayerColor> away = EnumSet.noneOf(PlayerColor.class);
    private final Map<PlayerColor,Integer> correct = new EnumMap<>(PlayerColor.class);
    private PlayerColor respondent;
    private GameEvent.QuestionAnswered staged;
    private boolean correctSubmission;

    MatchRewards(Map<PlayerColor,PlayerProfile> seats) {
        this.seats = Map.copyOf(seats);
        if (seats.values().stream().map(PlayerProfile::id).distinct().count()!=seats.size())
            throw new IllegalArgumentException("Duplicate profile");
    }

    UUID id() { return match; }
    Map<UUID,String> names() {
        var names = new HashMap<UUID,String>();
        seats.values().forEach(profile -> names.put(profile.id(),profile.name()));
        return Map.copyOf(names);
    }
    void checkpoint(Properties state) {
        state.setProperty("shop.match",match.toString());
        seats.forEach((color,profile) -> {
            String key="shop."+color.name()+".";
            state.setProperty(key+"profile",profile.id().toString());
            state.setProperty(key+"correct",correct.getOrDefault(color,0).toString());
            state.setProperty(key+"away",Boolean.toString(away.contains(color)));
        });
    }
    ShopItem look(PlayerColor color) {
        var profile = seats.get(color);
        return profile == null ? null : profile.equipped();
    }

    void control(PlayerColor color, boolean automated) {
        if (automated) away.add(color);
        else away.remove(color);
    }

    /** @param bought the computer answered for paws: a right answer then earns none, or buying would make a profit */
    void submitted(PlayerColor owner, GameEvent.QuestionAnswered answer, boolean bought) {
        respondent = seats.containsKey(owner) && !bought && !away.contains(owner) ? owner : null;
        staged = answer;
        correctSubmission = false;
    }

    @Override public void update(GameEvent event) {
        if (event == staged && event instanceof GameEvent.QuestionAnswered answer)
            correctSubmission = answer.correct();
    }

    void accepted(GameEvent.QuestionAnswered answer) {
        if (answer == staged && respondent != null && correctSubmission)
            correct.merge(respondent,1,Integer::sum);
        staged = null;
        respondent = null;
    }

    Map<UUID,Long> amounts(GameSession game) {
        if (game.cheetah()!=null || game.phase()!=GameSession.Phase.FINISHED
                || game.ranking().size()!=game.players().size()) return Map.of();
        var amounts = new HashMap<UUID,Long>();
        seats.forEach((color, profile) -> amounts.put(profile.id(),
                RewardRules.total(correct.getOrDefault(color,0),game.ranking().get(0)==color,!away.contains(color),
                        game.difficulty(),seats.size())));
        return Map.copyOf(amounts);
    }
}
