package org.crafterscr.craftersnpc.life;

import java.util.ArrayDeque;
import java.util.Deque;

/** Últimas frases de un NPC. */
public final class RecentPhrases {
    private static final int SIZE = 24;

    private final Deque<String> phrases = new ArrayDeque<>();

    boolean contains(String phrase) {
        return phrases.contains(phrase);
    }

    void add(String phrase) {
        phrases.addLast(phrase);
        if (phrases.size() > SIZE) {
            phrases.removeFirst();
        }
    }
}
