package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.SortedSet;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** The multi-pattern matcher the spoiler audit scans with: it must agree with {@code String.contains}. */
class SpoilerAuditMatcherTest {

  @Test
  void findsEveryPatternThatOccurs() {
    SpoilerAuditMatcher matcher = new SpoilerAuditMatcher(List.of("he", "she", "his", "hers"));
    assertThat(matcher.findAll("ushers")).containsExactly(0, 1, 3);
    assertThat(matcher.findAll("ahistory")).containsExactly(2);
    assertThat(matcher.findAll("xyz")).isEmpty();
  }

  @Test
  void aPatternInsideAnotherIsStillFound() {
    SpoilerAuditMatcher matcher = new SpoilerAuditMatcher(List.of("abcd", "bc", "c"));
    assertThat(matcher.findAll("zabcdz")).containsExactly(0, 1, 2);
    assertThat(matcher.findAll("xbcx")).containsExactly(1, 2);
  }

  @Test
  void overlappingOccurrencesAreAllFound() {
    SpoilerAuditMatcher matcher = new SpoilerAuditMatcher(List.of("aba", "bab"));
    assertThat(matcher.findAll("ababab")).containsExactly(0, 1);
  }

  @Test
  void patternsAtTheStartAndTheEndOfTheText() {
    SpoilerAuditMatcher matcher = new SpoilerAuditMatcher(List.of("start", "end"));
    assertThat(matcher.findAll("start middle end")).containsExactly(0, 1);
    assertThat(matcher.findAll("start")).containsExactly(0);
    assertThat(matcher.findAll("end")).containsExactly(1);
  }

  @Test
  void duplicatePatternsAreEachReported() {
    SpoilerAuditMatcher matcher = new SpoilerAuditMatcher(List.of("dup", "other", "dup"));
    assertThat(matcher.findAll("a dup b")).containsExactly(0, 2);
  }

  @Test
  void noPatternsAndNoTextMatchNothing() {
    assertThat(new SpoilerAuditMatcher(List.of()).findAll("anything")).isEmpty();
    assertThat(new SpoilerAuditMatcher(List.of("a")).findAll("")).isEmpty();
  }

  @Test
  void matchingIsCaseSensitiveBecauseTheCallerNormalises() {
    assertThat(new SpoilerAuditMatcher(List.of("abc")).findAll("ABC")).isEmpty();
  }

  @Test
  void anEmptyPatternIsRefused() {
    assertThatThrownBy(() -> new SpoilerAuditMatcher(List.of("ok", ""))).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void supplementaryCharactersAreMatchedAsTheyAre() {
    SpoilerAuditMatcher matcher = new SpoilerAuditMatcher(List.of("a\ud83d\ude00b"));
    assertThat(matcher.findAll("xa\ud83d\ude00by")).containsExactly(0);
    assertThat(matcher.findAll("xa\ud83d\ude01by")).isEmpty();
  }

  @Test
  void agreesWithContainsOnThousandsOfRandomInputs() {
    Random random = new Random(20261229L);
    for (int round = 0; round < 3000; round++) {
      List<String> patterns = new ArrayList<>();
      for (int p = random.nextInt(7); p >= 0; p--) {
        patterns.add(randomString(random, 1 + random.nextInt(5)));
      }
      String text = randomString(random, random.nextInt(40));
      SortedSet<Integer> expected = new TreeSet<>();
      for (int i = 0; i < patterns.size(); i++) {
        if (text.contains(patterns.get(i))) {
          expected.add(i);
        }
      }
      assertThat(new SpoilerAuditMatcher(patterns).findAll(text)).as("patterns %s in '%s'", patterns, text).isEqualTo(expected);
    }
  }

  private static String randomString(Random random, int length) {
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < length; i++) {
      b.append("ab c".charAt(random.nextInt(4)));
    }
    return b.toString();
  }
}
