package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** WCAG 2.2 AA colour contrast for the light and the dark palette, computed from the colours the stylesheet really uses. */
class ContrastTest {

  static String css() throws Exception {
    try (InputStream in = ContrastTest.class.getResourceAsStream("/portal/style.css")) {
      assertThat(in).as("the stylesheet is a resource of the module").isNotNull();
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  /** The relative luminance of an sRGB colour written {@code #rrggbb}, as WCAG defines it. */
  static double luminance(String hex) {
    int rgb = Integer.parseInt(hex.substring(1), 16);
    double[] channels = {(rgb >> 16 & 0xff) / 255.0, (rgb >> 8 & 0xff) / 255.0, (rgb & 0xff) / 255.0};
    for (int i = 0; i < 3; i++) {
      channels[i] = channels[i] <= 0.03928 ? channels[i] / 12.92 : Math.pow((channels[i] + 0.055) / 1.055, 2.4);
    }
    return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2];
  }

  static double ratio(String a, String b) {
    double la = luminance(a);
    double lb = luminance(b);
    return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
  }

  /** The custom properties of the first {@code :root} block that follows {@code from} in the stylesheet. */
  private static Map<String, String> properties(String css, int from) {
    int open = css.indexOf(":root", from);
    int start = css.indexOf('{', open);
    int end = css.indexOf('}', start);
    Map<String, String> found = new TreeMap<>();
    Matcher m = Pattern.compile("--([a-z-]+):\\s*(#[0-9a-fA-F]{6})\\s*;").matcher(css.substring(start, end));
    while (m.find()) {
      found.put(m.group(1), m.group(2).toLowerCase(Locale.ROOT));
    }
    return found;
  }

  @Test
  void theRatioFunctionIsTheWcagOne() {
    assertThat(ratio("#000000", "#ffffff")).isEqualTo(21.0, org.assertj.core.data.Offset.offset(0.0001));
    assertThat(ratio("#ffffff", "#ffffff")).isEqualTo(1.0, org.assertj.core.data.Offset.offset(0.0001));
    assertThat(ratio("#777777", "#ffffff")).isBetween(4.4, 4.5);
    assertThat(ratio("#767676", "#ffffff")).isBetween(4.5, 4.6);
  }

  @Test
  void contrastPairsMeetWcagAAInBothPalettes() {
    for (PageTemplate.Palette palette : PageTemplate.PALETTE) {
      for (PageTemplate.Pair pair : PageTemplate.PAIRS) {
        String foreground = palette.colours().get(pair.foreground());
        String background = palette.colours().get(pair.background());
        assertThat(foreground).as(palette.scheme() + " " + pair.foreground()).isNotNull();
        assertThat(background).as(palette.scheme() + " " + pair.background()).isNotNull();
        assertThat(ratio(foreground, background)).as(palette.scheme() + ": " + pair.foreground() + " on " + pair.background()).isGreaterThanOrEqualTo(pair.minimum());
      }
    }
  }

  @Test
  void everyTextPairNeedsAtLeastFourPointFiveAndNoPairIsWeakerThanThree() {
    assertThat(PageTemplate.PAIRS).allSatisfy(p -> assertThat(p.minimum()).isIn(3.0, 4.5));
    assertThat(PageTemplate.PAIRS.stream().filter(p -> p.minimum() == 4.5).map(PageTemplate.Pair::foreground)).contains("fg", "muted", "link", "visited", "skip-fg");
  }

  @Test
  void theStylesheetUsesExactlyThePaletteInPageTemplate() throws Exception {
    String css = css();
    int dark = css.indexOf("@media (prefers-color-scheme: dark)");
    assertThat(dark).as("a dark palette is declared with prefers-color-scheme").isPositive();
    Map<String, String> light = properties(css, 0);
    Map<String, String> darkProperties = properties(css, dark);
    PageTemplate.Palette lightPalette = PageTemplate.PALETTE.get(0);
    PageTemplate.Palette darkPalette = PageTemplate.PALETTE.get(1);
    assertThat(lightPalette.scheme()).isEqualTo("light");
    assertThat(darkPalette.scheme()).isEqualTo("dark");
    assertThat(light).isEqualTo(lightPalette.colours());
    assertThat(darkProperties).isEqualTo(darkPalette.colours());
  }

  @Test
  void theLightPaletteComesFirstSoItIsTheDefault() throws Exception {
    String css = css();
    assertThat(css.indexOf(":root")).isLessThan(css.indexOf("@media (prefers-color-scheme: dark)"));
  }

  @Test
  void everyColourTheStylesheetUsesComesFromThePalette() throws Exception {
    String css = css();
    // a literal colour outside the two palette blocks would escape the contrast check
    String withoutPalettes = css.replaceAll("(?s):root\\s*\\{[^}]*\\}", "");
    assertThat(withoutPalettes).doesNotContainPattern("#[0-9a-fA-F]{3,8}\\b").doesNotContainPattern("\\brgba?\\(").doesNotContainPattern("\\bhsla?\\(");
  }

  @Test
  void focusIsVisibleAndNeverSuppressed() throws Exception {
    String css = css();
    assertThat(css).contains(":focus-visible");
    assertThat(css).doesNotContainPattern("outline\\s*:\\s*(none|0)\\b");
    assertThat(css).doesNotContainPattern("outline-width\\s*:\\s*0");
  }

  @Test
  void theMeasureIsReadableAndTheTextCanBeResized() throws Exception {
    String css = css();
    Matcher m = Pattern.compile("--measure:\\s*(\\d+)ch\\s*;").matcher(css);
    assertThat(m.find()).as("a --measure in ch").isTrue();
    assertThat(Integer.parseInt(m.group(1))).isBetween(45, 80);
    assertThat(css).contains("max-width: var(--measure)");
    assertThat(css).doesNotContainPattern("font-size\\s*:\\s*\\d+(\\.\\d+)?px");
  }

  @Test
  void noUrlInAssets() throws Exception {
    String css = css();
    assertThat(css).doesNotContain("http://").doesNotContain("https://").doesNotContain("//").doesNotContain("@import").doesNotContain("@font-face").doesNotContainIgnoringCase("url(");
  }

  @Test
  void aHiddenElementStaysHiddenWhateverItsDisplay() throws Exception {
    assertThat(css()).containsPattern("\\[hidden\\]\\s*\\{\\s*display:\\s*none\\s*!important");
  }

  @Test
  void theSkipLinkAppearsWhenFocused() throws Exception {
    String css = css();
    assertThat(css).contains(".skip-link").contains(".skip-link:focus");
  }
}
