package model;

public interface GameSubject {
    void addObserver(GameObserver observer);
    void removeObserver(GameObserver observer);
    /** Publish on the session owner's thread. Reentrant events follow the current delivery. */
    void notifyObservers(GameEvent event);
}
