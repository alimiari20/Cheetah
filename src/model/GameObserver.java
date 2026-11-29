package model;

@FunctionalInterface
public interface GameObserver {
    void update(GameEvent event);
}
