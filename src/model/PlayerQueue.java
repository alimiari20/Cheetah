package model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One window's waiting list. No references to live seats or controllers. */
public final class PlayerQueue {
    public enum Result { ADDED, INVALID, DUPLICATE }
    private final List<String> names = new ArrayList<>();

    public synchronized List<String> snapshot() { return List.copyOf(names); }

    public synchronized Result add(String input, List<String> seated) {
        if (input == null || input.length() > 24 || input.codePoints().anyMatch(Character::isISOControl))
            return Result.INVALID;
        String name = input.strip();
        if (name.isEmpty() || name.codePoints().allMatch(c -> Character.isSpaceChar(c)
                || Character.getType(c) == Character.FORMAT)) return Result.INVALID;
        if (contains(names, name) || contains(seated, name)) return Result.DUPLICATE;
        names.add(name);
        return Result.ADDED;
    }

    private static boolean contains(List<String> list, String name) {
        return list.stream().anyMatch(n -> name.equalsIgnoreCase(n.strip()));
    }

    public synchronized boolean move(String name, int offset) {
        int index = names.indexOf(name);
        if (index < 0 || (offset != 1 && offset != -1)
                || index + offset < 0 || index + offset >= names.size()) return false;
        Collections.swap(names, index, index + offset);
        return true;
    }

    public synchronized boolean remove(String name) { return names.remove(name); }

    public synchronized List<String> joining(List<String> seats) {
        return names.stream().filter(name -> contains(seats, name)).toList();
    }

    /** Called only after setup succeeds, never on a rematch or resume. */
    public synchronized void started(List<String> seats) {
        names.removeIf(name -> contains(seats, name));
    }
}
