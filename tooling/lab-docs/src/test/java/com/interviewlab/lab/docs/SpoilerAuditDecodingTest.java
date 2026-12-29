package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import java.text.Normalizer;
import org.junit.jupiter.api.Test;

/**
 * The decoding steps the spoiler audit applies before it compares text: HTML entities, percent
 * encoding, script and JSON string escapes, tag removal, and the normalisation of the comparison.
 */
class SpoilerAuditDecodingTest {

  // ---- HTML entities

  @Test
  void namedDecimalAndHexadecimalEntitiesAreDecoded() {
    assertThat(SpoilerAuditDecoding.htmlEntities("&lt;b&gt; &amp; &quot;q&quot; &apos;")).isEqualTo("<b> & \"q\" '");
    assertThat(SpoilerAuditDecoding.htmlEntities("&#65;&#x41;&#X41;&#x1F600;&#128512;")).isEqualTo("AAA\ud83d\ude00\ud83d\ude00");
    assertThat(SpoilerAuditDecoding.htmlEntities("caf&eacute; &hellip; &notin; &NotEqualTilde;")).isEqualTo("caf\u00e9 \u2026 \u2209 \u2242\u0338");
  }

  @Test
  void aNumericReferenceMayLackItsSemicolonAsInABrowser() {
    assertThat(SpoilerAuditDecoding.htmlEntities("&#65x &#x41g")).isEqualTo("Ax Ag");
  }

  @Test
  void anInvalidNumericReferenceIsTheReplacementCharacter() {
    String bad = "\ufffd";
    assertThat(SpoilerAuditDecoding.htmlEntities("&#0; &#xD800; &#x110000; &#99999999999999999999;")).isEqualTo(bad + " " + bad + " " + bad + " " + bad);
  }

  @Test
  void textThatOnlyLooksLikeAnEntityIsLeftAlone() {
    for (String text : new String[] {"&bogus;", "&amp", "AT&T;", "a & b", "&;", "&#;", "&#x;", "&", "&&", "a&", "&#", "&lt"}) {
      assertThat(SpoilerAuditDecoding.htmlEntities(text)).as(text).isEqualTo(text);
    }
  }

  @Test
  void oneCallDecodesOneLayer() {
    assertThat(SpoilerAuditDecoding.htmlEntities("&amp;lt;")).isEqualTo("&lt;");
    assertThat(SpoilerAuditDecoding.htmlEntities("&amp;#65;")).isEqualTo("&#65;");
  }

  // ---- percent encoding

  @Test
  void percentEscapesAreDecodedAsUtf8() {
    assertThat(SpoilerAuditDecoding.percent("a%20b%3Cc%3e%25")).isEqualTo("a b<c>%");
    assertThat(SpoilerAuditDecoding.percent("%e2%82%AC%C3%A9")).isEqualTo("\u20ac\u00e9");
    assertThat(SpoilerAuditDecoding.percent("%F0%9F%98%80")).isEqualTo("\ud83d\ude00");
  }

  @Test
  void textThatOnlyLooksPercentEncodedIsLeftAlone() {
    for (String text : new String[] {"%zz", "%3", "100%", "%", "a%b", "%%", "50% off", "+", "%g1"}) {
      assertThat(SpoilerAuditDecoding.percent(text)).as(text).isEqualTo(text);
    }
  }

  @Test
  void anInvalidByteSequenceDoesNotFail() {
    assertThat(SpoilerAuditDecoding.percent("x%FFy")).isEqualTo("x\ufffdy");
  }

  @Test
  void oneCallDecodesOneLayerOfPercent() {
    assertThat(SpoilerAuditDecoding.percent("%253C")).isEqualTo("%3C");
  }

  // ---- script and JSON string escapes

  @Test
  void unicodeHexAndSingleCharacterEscapesAreDecoded() {
    assertThat(SpoilerAuditDecoding.scriptEscapes("\\u003c\\u003C\\x3c\\x3C")).isEqualTo("<<<<");
    assertThat(SpoilerAuditDecoding.scriptEscapes("\\u{1F600}\\u{41}")).isEqualTo("\ud83d\ude00A");
    assertThat(SpoilerAuditDecoding.scriptEscapes("\\ud83d\\ude00")).isEqualTo("\ud83d\ude00");
    assertThat(SpoilerAuditDecoding.scriptEscapes("a\\nb\\rc\\td\\be\\ff\\vg\\0h")).isEqualTo("a\nb\rc\td\be\ff\u000bg\u0000h");
    assertThat(SpoilerAuditDecoding.scriptEscapes("\\\"q\\\" \\'s\\' \\\\ \\/")).isEqualTo("\"q\" 's' \\ /");
  }

  @Test
  void aBackslashBeforeALineBreakIsALineContinuation() {
    assertThat(SpoilerAuditDecoding.scriptEscapes("ab\\\ncd\\\r\nef\\\rgh")).isEqualTo("abcdefgh");
  }

  @Test
  void anUnknownEscapeIsTheCharacterItself() {
    assertThat(SpoilerAuditDecoding.scriptEscapes("\\q\\Q\\-")).isEqualTo("qQ-");
  }

  @Test
  void aMalformedEscapeIsLeftAlone() {
    for (String text : new String[] {"\\u12", "\\u12g4", "\\x4", "\\xzz", "\\u{110000}", "\\u{}", "\\u{41", "tail\\"}) {
      assertThat(SpoilerAuditDecoding.scriptEscapes(text)).as(text).isEqualTo(text);
    }
  }

  @Test
  void oneCallDecodesOneLayerOfEscapes() {
    assertThat(SpoilerAuditDecoding.scriptEscapes("\\\\u003c")).isEqualTo("\\u003c");
  }

  // ---- tag removal

  @Test
  void tagsAreReplacedByTheGivenText() {
    assertThat(SpoilerAuditDecoding.stripTags("<b>x</b> <span class=\"k\">y</span>", "")).isEqualTo("x y");
    assertThat(SpoilerAuditDecoding.stripTags("a<br>b<br/>c", " ")).isEqualTo("a b c");
    assertThat(SpoilerAuditDecoding.stripTags("re<wbr>turn", "")).isEqualTo("return");
  }

  @Test
  void aGreaterThanSignInsideAQuotedAttributeDoesNotEndTheTag() {
    assertThat(SpoilerAuditDecoding.stripTags("<a title=\"a>b\" href='x>y'>t</a>", "")).isEqualTo("t");
  }

  @Test
  void commentsDoctypesAndProcessingInstructionsAreRemoved() {
    assertThat(SpoilerAuditDecoding.stripTags("a<!-- x > y -->b", "")).isEqualTo("ab");
    assertThat(SpoilerAuditDecoding.stripTags("<!DOCTYPE html><?xml version=\"1.0\"?>t", "")).isEqualTo("t");
    assertThat(SpoilerAuditDecoding.stripTags("a<!-- never closed", "")).isEqualTo("a");
  }

  @Test
  void aLessThanSignThatDoesNotStartATagIsText() {
    assertThat(SpoilerAuditDecoding.stripTags("a < b, x<3, <<, 1<2", "")).isEqualTo("a < b, x<3, <<, 1<2");
  }

  @Test
  void anUnterminatedTagRunsToTheEnd() {
    assertThat(SpoilerAuditDecoding.stripTags("text <span class=\"x", "")).isEqualTo("text ");
  }

  // ---- normalisation

  @Test
  void normalisationFoldsCaseWidthAndPunctuation() {
    assertThat(SpoilerAudit.normalise("Hello,  World!!")).isEqualTo("hello world");
    assertThat(SpoilerAudit.normalise("\uff28\uff25\uff2c\uff2c\uff2f \uff57\uff4f\uff52\uff4c\uff44")).isEqualTo("hello world");
    assertThat(SpoilerAudit.normalise("o\ufb03ce")).isEqualTo("office");
    assertThat(SpoilerAudit.normalise("Stra\u00dfe")).isEqualTo("strasse");
    assertThat(SpoilerAudit.normalise("x\u00b2 \u2460")).isEqualTo("x2 1");
    assertThat(SpoilerAudit.normalise("a_b-c.d\te\nf")).isEqualTo("a b c d e f");
  }

  @Test
  void canonicallyEquivalentFormsNormaliseAlike() {
    String composed = "caf\u00e9";
    String decomposed = Normalizer.normalize(composed, Normalizer.Form.NFD);
    assertThat(decomposed).isNotEqualTo(composed);
    assertThat(SpoilerAudit.normalise(decomposed)).isEqualTo(SpoilerAudit.normalise(composed)).isEqualTo("caf\u00e9");
    assertThat(SpoilerAudit.normalise("\u00c9COLE")).isEqualTo(SpoilerAudit.normalise("\u00e9cole"));
  }

  @Test
  void aFinalSigmaAndAMedialSigmaFoldTogether() {
    assertThat(SpoilerAudit.normalise("\u039f\u0394\u039f\u03a3")).isEqualTo(SpoilerAudit.normalise("\u03bf\u03b4\u03bf\u03c3"));
    assertThat(SpoilerAudit.normalise("\u03bf\u03b4\u03bf\u03c2")).isEqualTo(SpoilerAudit.normalise("\u03bf\u03b4\u03bf\u03c3"));
  }

  @Test
  void separatorsAreTrimmedAndNothingBecomesNothing() {
    assertThat(SpoilerAudit.normalise("  --a--  ")).isEqualTo("a");
    assertThat(SpoilerAudit.normalise("")).isEmpty();
    assertThat(SpoilerAudit.normalise("!!! ... ---")).isEmpty();
    assertThat(SpoilerAudit.normalise("\ud83d\ude00 x \ud83d\ude00")).isEqualTo("x");
  }

  @Test
  void digitsAndNonLatinLettersAreKept() {
    assertThat(SpoilerAudit.normalise("DS-ARRAY-001")).isEqualTo("ds array 001");
    assertThat(SpoilerAudit.normalise("\u65e5\u672c\u8a9e, \u0440\u0443\u0441\u0441\u043a\u0438\u0439")).isEqualTo("\u65e5\u672c\u8a9e \u0440\u0443\u0441\u0441\u043a\u0438\u0439");
  }
}
