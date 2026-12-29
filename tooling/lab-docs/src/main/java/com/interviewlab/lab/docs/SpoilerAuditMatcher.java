package com.interviewlab.lab.docs;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * Finds which of many patterns occur in a text, in one pass over the text (the Aho-Corasick automaton).
 * The spoiler audit has thousands of secrets and megabytes of output, so asking {@code contains} once per
 * secret would be quadratic. Matching is exact, on UTF-16 code units; callers normalise first.
 */
final class SpoilerAuditMatcher {

  /** The transitions of each state; state 0 is the root. */
  private final List<Map<Character, Integer>> next = new ArrayList<>();
  /** For each state, the patterns that end exactly there (null if none). */
  private final List<List<Integer>> ending = new ArrayList<>();
  private int[] failure;
  /** For each state, the nearest state on its failure chain at which a pattern ends (0 if none). */
  private int[] dictionary;

  SpoilerAuditMatcher(List<String> patterns) {
    next.add(new HashMap<>());
    ending.add(null);
    for (int index = 0; index < patterns.size(); index++) {
      String pattern = patterns.get(index);
      if (pattern.isEmpty()) {
        throw new IllegalArgumentException("a pattern must not be empty (index " + index + ")");
      }
      int state = 0;
      for (int i = 0; i < pattern.length(); i++) {
        char c = pattern.charAt(i);
        Integer to = next.get(state).get(c);
        if (to == null) {
          to = next.size();
          next.add(new HashMap<>());
          ending.add(null);
          next.get(state).put(c, to);
        }
        state = to;
      }
      if (ending.get(state) == null) {
        ending.set(state, new ArrayList<>());
      }
      ending.get(state).add(index);
    }
    link();
  }

  /** Breadth-first: a state's failure link is the longest proper suffix of its text that is also a prefix of a pattern. */
  private void link() {
    failure = new int[next.size()];
    dictionary = new int[next.size()];
    ArrayDeque<Integer> queue = new ArrayDeque<>(next.get(0).values());
    while (!queue.isEmpty()) {
      int state = queue.poll();
      for (Map.Entry<Character, Integer> edge : next.get(state).entrySet()) {
        int child = edge.getValue();
        int fallback = failure[state];
        while (fallback != 0 && !next.get(fallback).containsKey(edge.getKey())) {
          fallback = failure[fallback];
        }
        Integer target = next.get(fallback).get(edge.getKey());
        failure[child] = target == null ? 0 : target;
        dictionary[child] = ending.get(failure[child]) != null ? failure[child] : dictionary[failure[child]];
        queue.add(child);
      }
    }
  }

  /** The indexes (sorted) of the patterns that occur in {@code text}. */
  SortedSet<Integer> findAll(String text) {
    SortedSet<Integer> found = new TreeSet<>();
    int state = 0;
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      while (state != 0 && !next.get(state).containsKey(c)) {
        state = failure[state];
      }
      Integer to = next.get(state).get(c);
      state = to == null ? 0 : to;
      for (int at = ending.get(state) != null ? state : dictionary[state]; at != 0; at = dictionary[at]) {
        found.addAll(ending.get(at));
      }
    }
    return found;
  }
}
