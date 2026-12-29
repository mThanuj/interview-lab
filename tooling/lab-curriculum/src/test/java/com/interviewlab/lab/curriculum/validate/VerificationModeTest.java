package com.interviewlab.lab.curriculum.validate;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** The tag selection in {@link VerificationMode} must match the Surefire configuration of the module POM. */
class VerificationModeTest {

  private static String pom() throws IOException {
    Path dir = Path.of("").toAbsolutePath();
    while (dir != null && !Files.isDirectory(dir.resolve("modules"))) {
      dir = dir.getParent();
    }
    return Files.readString(dir.resolve("modules/020-data-structures/pom.xml"));
  }

  /** The text of one profile element by id. */
  private static String profile(String pom, String id) {
    Matcher m = Pattern.compile("(?s)<profile>\\s*<id>" + Pattern.quote(id) + "</id>(.*?)</profile>").matcher(pom);
    assertThat(m.find()).as("profile %s in the module POM", id).isTrue();
    return m.group(1);
  }

  private static String tag(String xml, String name) {
    Matcher m = Pattern.compile("<" + name + ">(.*?)</" + name + ">", Pattern.DOTALL).matcher(xml);
    return m.find() ? m.group(1).replace("&amp;", "&").trim() : null;
  }

  @Test
  void everyModeMatchesItsMavenProfile() throws IOException {
    String pom = pom();
    for (VerificationMode mode : VerificationMode.values()) {
      String profile = profile(pom, mode.mode());
      assertThat(tag(profile, "groups")).as("%s groups", mode.mode()).isEqualTo(mode.groups());
      String excluded = tag(profile, "excludedGroups");
      String viaProperty = tag(profile, "surefire.excludedGroups");
      String effective = excluded != null ? excluded : viaProperty;
      String expected = mode.excludedGroups() == null ? "none-excluded" : mode.excludedGroups();
      assertThat(effective).as("%s excluded groups", mode.mode()).isEqualTo(expected);
      assertThat(tag(profile, "lab.verification.mode")).as("%s stamped mode", mode.mode()).isEqualTo(mode.mode());
    }
  }

  @Test
  void selectionFollowsTheTagExpressions() {
    Set<String> none = Set.of();
    Set<String> ex = Set.of("exercise");
    Set<String> full = Set.of("exercise", "full");
    Set<String> stress = Set.of("exercise", "stress");
    assertThat(VerificationMode.LEARNER_QUICK.selects(ex)).isTrue();
    assertThat(VerificationMode.LEARNER_QUICK.selects(full)).isFalse();
    assertThat(VerificationMode.LEARNER_QUICK.selects(stress)).isFalse();
    assertThat(VerificationMode.LEARNER_QUICK.selects(none)).isFalse();
    assertThat(VerificationMode.LEARNER_VERIFY.selects(none)).isTrue();
    assertThat(VerificationMode.LEARNER_VERIFY.selects(full)).isTrue();
    assertThat(VerificationMode.LEARNER_VERIFY.selects(stress)).isFalse();
    assertThat(VerificationMode.LEARNER_STRESS.selects(stress)).isTrue();
    assertThat(VerificationMode.LEARNER_STRESS.selects(ex)).isFalse();
    assertThat(VerificationMode.REFERENCE_VERIFY.selects(stress)).isTrue();
    assertThat(VerificationMode.REFERENCE_VERIFY.selects(none)).isFalse();
  }

  @Test
  void aModeIsFoundByItsProfileId() {
    assertThat(VerificationMode.of("learner-verify")).isEqualTo(VerificationMode.LEARNER_VERIFY);
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> VerificationMode.of("nope"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
