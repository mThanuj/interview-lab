package com.interviewlab.lab.curriculum.integrity;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.integrity.MarkdownFences.Fence;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Where the fenced code blocks of a Markdown file are, as a renderer would find them. */
class MarkdownFencesTest {

  private static List<Fence> parse(String text) {
    return MarkdownFences.parse(text.lines().toList());
  }

  @Test
  void aFenceHasItsInfoItsContentAndItsLine() {
    List<Fence> fences = parse("# T\n\n```java snippet\nint x = 1;\nint y = 2;\n```\ntext\n");

    assertThat(fences).singleElement().satisfies(f -> {
      assertThat(f.openLine()).isEqualTo(3);
      assertThat(f.firstContentLine()).isEqualTo(4);
      assertThat(f.info()).isEqualTo("java snippet");
      assertThat(f.language()).isEqualTo("java");
      assertThat(f.content()).containsExactly("int x = 1;", "int y = 2;");
      assertThat(f.closed()).isTrue();
    });
  }

  @Test
  void aFenceWithNoInfoHasNoLanguage() {
    assertThat(parse("```\nx\n```\n")).singleElement().satisfies(f -> assertThat(f.language()).isEmpty());
  }

  @Test
  void theLanguageEndsAtASpaceABraceOrAComma() {
    assertThat(parse("```java,ignore\nx\n```\n").get(0).language()).isEqualTo("java");
    assertThat(parse("```java{.x}\nx\n```\n").get(0).language()).isEqualTo("java");
    assertThat(parse("```javascript\nx\n```\n").get(0).language()).isEqualTo("javascript");
  }

  @Test
  void tildeFencesWorkAndAreClosedOnlyByTildes() {
    List<Fence> fences = parse("~~~java\na\n```\nb\n~~~\n");

    assertThat(fences).singleElement().satisfies(f -> assertThat(f.content()).containsExactly("a", "```", "b"));
  }

  @Test
  void aLongerFenceMayContainShorterOnesAndIsClosedByAtLeastItsOwnLength() {
    List<Fence> fences = parse("````java\n```\nstill content\n```\n````\nafter\n");

    assertThat(fences).singleElement().satisfies(f -> assertThat(f.content()).containsExactly("```", "still content", "```"));
  }

  @Test
  void aClosingFenceMayBeLongerAndMayHaveTrailingSpaces() {
    assertThat(parse("```java\nx\n`````   \n")).singleElement().satisfies(f -> assertThat(f.closed()).isTrue());
  }

  @Test
  void aLineWithAnInfoStringDoesNotCloseAFence() {
    List<Fence> fences = parse("```java\nx\n```java\ny\n```\n");

    assertThat(fences).singleElement().satisfies(f -> assertThat(f.content()).containsExactly("x", "```java", "y"));
  }

  @Test
  void aShorterFenceDoesNotCloseALongerOne() {
    assertThat(parse("````java\nx\n```\n")).singleElement().satisfies(f -> assertThat(f.closed()).isFalse());
  }

  @Test
  void aShorterRunOfTheFenceCharacterFollowedBySpacesDoesNotCloseALongerFence() {
    List<Fence> fences = parse("````java\nx\n```   \ny\n````\n");

    assertThat(fences).singleElement().satisfies(f -> {
      assertThat(f.closed()).isTrue();
      assertThat(f.content()).containsExactly("x", "```   ", "y");
    });
  }

  @Test
  void anUnclosedFenceRunsToTheEndOfTheFile() {
    assertThat(parse("```java\nx\ny\n")).singleElement().satisfies(f -> {
      assertThat(f.closed()).isFalse();
      assertThat(f.content()).containsExactly("x", "y");
    });
  }

  @Test
  void twoFencesAreBothFoundInOrder() {
    List<Fence> fences = parse("```java\na\n```\n\n```text\nb\n```\n");

    assertThat(fences).extracting(Fence::openLine).containsExactly(1, 5);
    assertThat(fences).extracting(Fence::language).containsExactly("java", "text");
  }

  @Test
  void fewerThanThreeBackticksOrBackticksInTheInfoAreNotAFence() {
    assertThat(parse("``java\nx\n``\n")).isEmpty();
    assertThat(parse("```a`b\nx\n")).isEmpty();
    assertThat(parse("text ```java\nx\n")).isEmpty();
  }

  @Test
  void anIndentedFenceInAListItemIsFoundAndItsIndentationRemoved() {
    List<Fence> fences = parse("1. step\n\n    ```java\n    int x = 1;\n      int y = 2;\n    ```\n");

    assertThat(fences).singleElement().satisfies(f -> assertThat(f.content()).containsExactly("int x = 1;", "  int y = 2;"));
  }

  @Test
  void aFenceInABlockQuoteIsFoundAndTheQuoteMarkersRemoved() {
    List<Fence> fences = parse("> ```java\n> int x = 1;\n> ```\n");

    assertThat(fences).singleElement().satisfies(f -> {
      assertThat(f.language()).isEqualTo("java");
      assertThat(f.content()).containsExactly("int x = 1;");
      assertThat(f.closed()).isTrue();
    });
  }
}
